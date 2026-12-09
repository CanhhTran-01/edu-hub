package com.eduhub.aiassistant.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.aiassistant.api.dto.request.UploadKnowledgeSourceRequest;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceResponse;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceUploadWarningResponse;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceUploadWarningResponse.SimilarSourceResponse;
import com.eduhub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.aiassistant.application.exception.DuplicateKnowledgeSourceException;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort;
import com.eduhub.aiassistant.application.validation.AiAssistantRequestValidator;
import com.eduhub.aiassistant.domain.enums.KnowledgeSourceStatus;
import com.eduhub.aiassistant.domain.enums.KnowledgeSourceUploadWarningStatus;
import com.eduhub.aiassistant.domain.model.KnowledgeSource;
import com.eduhub.aiassistant.domain.repository.KnowledgeSourceRepository;
import com.eduhub.aiassistant.infrastructure.config.AiRagProperties;
import com.eduhub.identity.api.dto.response.UserInfoResponse;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.support.TransactionOperations;

class KnowledgeSourceServiceTest {
    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();

    AiAccessService accessService = mock(AiAccessService.class);
    KnowledgeSourceRepository sources = mock(KnowledgeSourceRepository.class);
    KnowledgeChunkPort chunks = mock(KnowledgeChunkPort.class);
    KnowledgeSourceSimilarityService similarityService = mock(KnowledgeSourceSimilarityService.class);
    AiRagProperties properties = new AiRagProperties();
    Clock clock = Clock.fixed(Instant.parse("2026-11-18T17:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    KnowledgeSourceService service = new KnowledgeSourceService(
            accessService,
            sources,
            chunks,
            properties,
            clock,
            new AiAssistantRequestValidator(VALIDATOR_FACTORY.getValidator()),
            similarityService,
            TransactionOperations.withoutTransaction());
    Jwt principal =
            Jwt.withTokenValue("token").header("alg", "HS256").subject("admin").build();

    @BeforeEach
    void authenticate() {
        when(accessService.requireAcademicAdmin(principal))
                .thenReturn(UserInfoResponse.builder().id(7L).build());
    }

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATOR_FACTORY.close();
    }

    @Test
    void rejectsInvalidUploadMetadataAndEffectivePeriodBeforeAccessingSources() {
        var invalidMetadata = uploadRequest();
        invalidMetadata.setPrevSourceId(0L);
        assertThatThrownBy(() -> service.upload(principal, invalidMetadata))
                .isInstanceOfSatisfying(AiAssistantException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(exception.getFieldErrors()).isEmpty();
                });

        var invalidPeriod = uploadRequest();
        invalidPeriod.setExpiryDate(invalidPeriod.getEffectiveDate().minusDays(1));
        assertThatThrownBy(() -> service.upload(principal, invalidPeriod))
                .isInstanceOfSatisfying(AiAssistantException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(exception.getFieldErrors().getFirst().getField()).isEqualTo("expiryDate");
                });
        verifyNoInteractions(sources, chunks);
    }

    @Test
    void duplicateHashDoesNotCreateVersionOrModifyExistingIndex() {
        KnowledgeSource existing = KnowledgeSource.builder().title("Quy chế").build();
        existing.setId(8L);
        when(sources.findByFileHashAndDeletedFalse(anyString())).thenReturn(Optional.of(existing));
        var request = uploadRequest();
        request.setConfirmSimilar(true);
        assertThatThrownBy(() -> service.upload(principal, request))
                .isInstanceOfSatisfying(DuplicateKnowledgeSourceException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.KNOWLEDGE_SOURCE_DUPLICATE);
                    assertThat(exception.getDuplicateSource().id()).isEqualTo(8L);
                });
        verify(sources, never()).saveAndFlush(any());
        verifyNoInteractions(chunks, similarityService);
    }

    @Test
    void similarUploadReturnsWarningBeforeWritingAndConfirmationCanReplaceSource() {
        when(sources.findByFileHashAndDeletedFalse(anyString())).thenReturn(Optional.empty());
        var effectiveDate = LocalDate.of(2026, 1, 1);
        var matchingSource = new SimilarSourceResponse(8L, "Quy chế", "quy-che.txt", effectiveDate, 88, true);
        when(similarityService.findSimilarSources(eq("quy-che.txt"), any(byte[].class)))
                .thenReturn(List.of(matchingSource));
        var request = uploadRequest();
        assertThat(service.upload(principal, request))
                .isInstanceOfSatisfying(KnowledgeSourceUploadWarningResponse.class, warning -> {
                    assertThat(warning.status()).isEqualTo(KnowledgeSourceUploadWarningStatus.SIMILAR);
                    assertThat(warning.similarSources()).containsExactly(matchingSource);
                });
        verify(sources, never()).saveAndFlush(any());
        verify(sources, never()).storeOriginalFile(anyLong(), any());
        verifyNoInteractions(chunks);

        request.setConfirmSimilar(true);
        request.setPrevSourceId(8L);
        var previous =
                KnowledgeSource.builder().status(KnowledgeSourceStatus.ACTIVE).build();
        previous.setId(8L);
        when(sources.findForUpdate(8L)).thenReturn(Optional.of(previous));
        when(sources.saveAndFlush(any())).thenAnswer(invocation -> {
            KnowledgeSource source = invocation.getArgument(0);
            source.setId(9L);
            return source;
        });
        var uploaded = (KnowledgeSourceResponse) service.upload(principal, request);
        assertThat(uploaded.prevSourceId()).isEqualTo(8L);
        verify(sources).storeOriginalFile(eq(9L), any(byte[].class));
        verify(similarityService).findSimilarSources(eq("quy-che.txt"), any(byte[].class));
    }

    @Test
    void uploadStoresOriginalAndQueuesProcessingWithoutEmbedding() {
        when(sources.findByFileHashAndDeletedFalse(anyString())).thenReturn(Optional.empty());
        when(sources.saveAndFlush(any())).thenAnswer(invocation -> {
            KnowledgeSource source = invocation.getArgument(0);
            source.setId(8L);
            return source;
        });
        var response = (KnowledgeSourceResponse) service.upload(principal, uploadRequest());
        assertThat(response.status()).isEqualTo(KnowledgeSourceStatus.PROCESSING);
        assertThat(response.uploadedBy()).isEqualTo(7L);
        assertThat(response.uploadedAt()).isEqualTo(LocalDateTime.of(2026, 11, 19, 0, 0));
        verify(sources).storeOriginalFile(eq(8L), any(byte[].class));
        verify(chunks, never()).storeChunks(anyLong(), anyString(), anyList());
    }

    @Test
    void deleteKeepsSourceMetadataAndOnlyRemovesFileAndVectors() {
        var source = KnowledgeSource.builder()
                .title("Quy chế")
                .status(KnowledgeSourceStatus.ACTIVE)
                .build();
        source.setId(8L);
        when(sources.findForUpdate(8L)).thenReturn(Optional.of(source));
        service.deleteSource(principal, 8L);
        assertThat(source.isDeleted()).isTrue();
        assertThat(source.getStatus()).isEqualTo(KnowledgeSourceStatus.DELETED);
        assertThat(source.getTitle()).isEqualTo("Quy chế");
        verify(sources).storeOriginalFile(8L, null);
        verify(chunks).removeSourceVectors(8L);
        verify(sources, never()).delete(any(KnowledgeSource.class));
    }

    private UploadKnowledgeSourceRequest uploadRequest() {
        var request = new UploadKnowledgeSourceRequest();
        request.setFile(new MockMultipartFile(
                "file",
                "quy-che.txt",
                "text/plain",
                "Quy chế đào tạo".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        request.setTitle("Quy chế đào tạo");
        request.setDocumentType("Quy chế");
        request.setEffectiveDate(LocalDate.of(2026, 1, 1));
        return request;
    }

    @ParameterizedTest
    @EnumSource(
            value = KnowledgeSourceStatus.class,
            names = {"PROCESSING", "ACTIVE", "INACTIVE", "FAILED"})
    void downloadReturnsOriginalBytesEvenWhenSourceIsInactiveFailedOrExpired(KnowledgeSourceStatus status) {
        KnowledgeSource source = KnowledgeSource.builder()
                .originalFilename("Quy chế đào tạo.PDF")
                .status(status)
                .expiryDate(LocalDate.of(2025, 1, 1))
                .build();
        byte[] originalFile = new byte[] {0, 1, -1, 2};
        when(sources.findByIdAndDeletedFalse(8L)).thenReturn(Optional.of(source));
        when(sources.findOriginalFile(8L)).thenReturn(originalFile);
        var download = service.downloadSourceFile(principal, 8L);
        assertThat(download.filename()).isEqualTo("Quy chế đào tạo.PDF");
        assertThat(download.contentType()).isEqualTo("application/pdf");
        assertThat(download.fileBytes()).containsExactly(originalFile);
        verify(accessService).requireAcademicAdmin(principal);
        verifyNoInteractions(chunks);
        verify(sources, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource({
        "document.docx, application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "document.txt, text/plain;charset=UTF-8",
        "document.bin, application/octet-stream"
    })
    void downloadUsesTheFileFormatRatherThanTheBusinessDocumentType(String filename, String contentType) {
        KnowledgeSource source = KnowledgeSource.builder()
                .originalFilename(filename)
                .documentType("Quy chế")
                .build();
        when(sources.findByIdAndDeletedFalse(8L)).thenReturn(Optional.of(source));
        when(sources.findOriginalFile(8L)).thenReturn(new byte[] {1});
        assertThat(service.downloadSourceFile(principal, 8L).contentType()).isEqualTo(contentType);
    }

    @Test
    void downloadRemovesPathsAndHeaderControlCharactersFromTheFilename() {
        KnowledgeSource source = KnowledgeSource.builder()
                .originalFilename("C:\\uploads\\Quy chế\r\n.pdf")
                .build();
        when(sources.findByIdAndDeletedFalse(8L)).thenReturn(Optional.of(source));
        when(sources.findOriginalFile(8L)).thenReturn(new byte[] {1});
        assertThat(service.downloadSourceFile(principal, 8L).filename()).isEqualTo("Quy chế__.pdf");
    }

    @Test
    void downloadRejectsMissingOrDeletedSourceBeforeReadingTheFile() {
        assertThatThrownBy(() -> service.downloadSourceFile(principal, 8L))
                .isInstanceOfSatisfying(AiAssistantException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.KNOWLEDGE_SOURCE_NOT_FOUND));
        verify(sources, never()).findOriginalFile(any());
    }

    @Test
    void downloadReportsLegacySourcesWithoutOriginalFilesAsNotFound() {
        when(sources.findByIdAndDeletedFalse(8L))
                .thenReturn(Optional.of(KnowledgeSource.builder().build()));
        assertThatThrownBy(() -> service.downloadSourceFile(principal, 8L))
                .isInstanceOfSatisfying(AiAssistantException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.KNOWLEDGE_SOURCE_FILE_NOT_FOUND));
    }

    @Test
    void downloadChecksAccessBeforeAnyFileOrMetadataRead() {
        when(accessService.requireAcademicAdmin(principal)).thenThrow(new AiAssistantException(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> service.downloadSourceFile(principal, 8L)).isInstanceOf(AiAssistantException.class);
        verifyNoInteractions(sources, chunks);
    }
}

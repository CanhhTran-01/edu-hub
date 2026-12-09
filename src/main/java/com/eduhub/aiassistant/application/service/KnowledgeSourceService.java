package com.eduhub.aiassistant.application.service;

import com.eduhub.aiassistant.api.dto.request.SearchKnowledgeSourcesRequest;
import com.eduhub.aiassistant.api.dto.request.UploadKnowledgeSourceRequest;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceDownloadResponse;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceResponse;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceUploadResponse;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceUploadWarningResponse;
import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceUploadWarningResponse.SourceResponse;
import com.eduhub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.aiassistant.application.exception.DuplicateKnowledgeSourceException;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort;
import com.eduhub.aiassistant.application.specification.KnowledgeSourceSpecification;
import com.eduhub.aiassistant.application.validation.AiAssistantRequestValidator;
import com.eduhub.aiassistant.domain.enums.KnowledgeSourceStatus;
import com.eduhub.aiassistant.domain.enums.KnowledgeSourceUploadWarningStatus;
import com.eduhub.aiassistant.domain.model.KnowledgeSource;
import com.eduhub.aiassistant.domain.repository.KnowledgeSourceRepository;
import com.eduhub.aiassistant.infrastructure.config.AiRagProperties;
import com.eduhub.shared.common.PageResponse;
import com.eduhub.shared.exception.ErrorCode;
import java.io.IOException;
import java.security.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.*;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.multipart.MultipartFile;

/** Quản trị nguồn; trạng thái PROCESSING lưu trong DB đồng thời là công việc chờ worker nhận sau commit. */
@Service
@RequiredArgsConstructor
@Slf4j
public class KnowledgeSourceService {
    private final AiAccessService accessService;
    private final KnowledgeSourceRepository sourceRepository;
    private final KnowledgeChunkPort chunkPort;
    private final AiRagProperties properties;
    private final Clock clock;
    private final AiAssistantRequestValidator requestValidator;
    private final KnowledgeSourceSimilarityService similarityService;
    private final TransactionOperations uploadTransaction;

    public KnowledgeSourceUploadResponse upload(Jwt principal, UploadKnowledgeSourceRequest request) {
        Long actorId = accessService.requireAcademicAdmin(principal).getId();
        requestValidator.validateRequest(request);
        validateUploadFile(request.getFile());
        validateSourceEffectivePeriod(request.getEffectiveDate(), request.getExpiryDate());
        byte[] originalFile = readOriginalFile(request.getFile());
        String fileHash = hashFile(originalFile);
        rejectDuplicateFile(fileHash);

        // Tính tương đồng ngoài transaction ghi. Cảnh báo kết thúc request trước khi tạo nguồn.
        if (!request.isConfirmSimilar()) {
            var similarSources = similarityService.findSimilarSources(
                    Objects.requireNonNull(request.getFile().getOriginalFilename()).trim(), originalFile);
            if (!similarSources.isEmpty()) {
                rejectDuplicateFile(fileHash);
                return new KnowledgeSourceUploadWarningResponse(
                        KnowledgeSourceUploadWarningStatus.SIMILAR, null, similarSources);
            }
        }
        try {
            return uploadTransaction.execute(
                    transaction -> storeAcceptedUpload(actorId, request, fileHash, originalFile));
        } catch (DataIntegrityViolationException exception) {
            // Sau rollback có thể đọc nguồn đã thắng ở ràng buộc hash khi hai lượt upload đến cùng lúc.
            rejectDuplicateFile(fileHash);
            throw exception;
        }
    }

    private KnowledgeSourceResponse storeAcceptedUpload(
            Long actorId, UploadKnowledgeSourceRequest request, String fileHash, byte[] originalFile) {
        rejectDuplicateFile(fileHash);
        if (request.getPrevSourceId() != null) lockAndValidatePredecessorForUpload(request.getPrevSourceId());
        // PROCESSING và tệp gốc cùng transaction; worker chỉ nhìn thấy nguồn sau commit.
        KnowledgeSource source = saveProcessingSource(actorId, request, fileHash, originalFile);
        // TODO(AUDIT_LOG): Lưu kết quả sau commit khi có audit; không lưu hash hoặc nội dung tệp vào log.
        log.info("Yêu cầu nạp nguồn tri thức: actorId={}, sourceId={}", actorId, source.getId());
        return response(source);
    }

    @Transactional(readOnly = true)
    public PageResponse<KnowledgeSourceResponse> findSources(Jwt principal, SearchKnowledgeSourcesRequest request) {
        accessService.requireAcademicAdmin(principal);
        requestValidator.validateRequest(request);
        var sources = sourceRepository.findAll(
                KnowledgeSourceSpecification.matches(request.getKeyword(), request.getStatus()),
                PageRequest.of(request.getPage(), request.getSize(), Sort.by(Sort.Direction.DESC, "id")));
        return PageResponse.<KnowledgeSourceResponse>builder()
                .content(sources.getContent().stream().map(this::response).toList())
                .pageNumber(sources.getNumber())
                .pageSize(sources.getSize())
                .totalElements(sources.getTotalElements())
                .totalPages(sources.getTotalPages())
                .isLast(sources.isLast())
                .build();
    }

    @Transactional(readOnly = true)
    public KnowledgeSourceResponse findSource(Jwt principal, Long sourceId) {
        accessService.requireAcademicAdmin(principal);
        return response(sourceRepository
                .findByIdAndDeletedFalse(sourceId)
                .orElseThrow(() -> new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_NOT_FOUND)));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public KnowledgeSourceDownloadResponse downloadSourceFile(Jwt principal, Long sourceId) {
        accessService.requireAcademicAdmin(principal);
        KnowledgeSource source = sourceRepository
                .findByIdAndDeletedFalse(sourceId)
                .orElseThrow(() -> new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_NOT_FOUND));
        byte[] fileBytes = sourceRepository.findOriginalFile(sourceId);
        if (fileBytes == null || fileBytes.length == 0) {
            throw new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_FILE_NOT_FOUND);
        }

        // Trạng thái/ngày hiệu lực chỉ giới hạn RAG; quản trị vẫn tải được bản lỗi hoặc đã ngừng sử dụng.
        // Bỏ đường dẫn và ký tự điều khiển trước khi dùng tên tệp cho Content-Disposition.
        String filename = source.getOriginalFilename();
        if (filename != null) {
            filename = filename.replace('\\', '/');
            filename = filename.substring(filename.lastIndexOf('/') + 1)
                    .replaceAll("\\p{Cntrl}", "_")
                    .trim();
        }
        if (filename == null || filename.isBlank() || filename.equals(".") || filename.equals("..")) {
            filename = "knowledge-source-" + sourceId;
        }
        String lowercaseFilename = filename.toLowerCase(Locale.ROOT);
        String contentType;
        if (lowercaseFilename.endsWith(".pdf")) contentType = "application/pdf";
        else if (lowercaseFilename.endsWith(".docx")) {
            contentType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        } else if (lowercaseFilename.endsWith(".txt")) contentType = "text/plain;charset=UTF-8";
        else contentType = "application/octet-stream";
        return new KnowledgeSourceDownloadResponse(filename, contentType, fileBytes);
    }

    @Transactional
    public KnowledgeSourceResponse deactivateSource(Jwt principal, Long sourceId) {
        Long actorId = accessService.requireAcademicAdmin(principal).getId();
        deactivateDuePredecessors();
        KnowledgeSource source = lockSource(sourceId);
        if (source.getStatus() != KnowledgeSourceStatus.ACTIVE
                && source.getStatus() != KnowledgeSourceStatus.INACTIVE) {
            throw new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_STATE_INVALID);
        }
        source.setStatus(KnowledgeSourceStatus.INACTIVE);
        log.info("Vô hiệu hóa nguồn tri thức: actorId={}, sourceId={}", actorId, sourceId);
        return response(source);
    }

    @Transactional
    public KnowledgeSourceResponse activateSource(Jwt principal, Long sourceId) {
        Long actorId = accessService.requireAcademicAdmin(principal).getId();
        KnowledgeSource source = lockSource(sourceId);
        if ((source.getStatus() != KnowledgeSourceStatus.INACTIVE && source.getStatus() != KnowledgeSourceStatus.ACTIVE)
                || !chunkPort.hasCompleteIndex(sourceId)
                || hasNewerSource(sourceId)
                || (source.getExpiryDate() != null && source.getExpiryDate().isBefore(LocalDate.now(clock)))) {
            throw new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_STATE_INVALID);
        }
        source.setStatus(KnowledgeSourceStatus.ACTIVE);
        sourceRepository.flush();
        deactivateDuePredecessors();
        log.info("Kích hoạt nguồn tri thức: actorId={}, sourceId={}", actorId, sourceId);
        return response(source);
    }

    @Transactional
    public KnowledgeSourceResponse reprocessSource(Jwt principal, Long sourceId) {
        Long actorId = accessService.requireAcademicAdmin(principal).getId();
        KnowledgeSource source = lockSource(sourceId);
        if (source.getStatus() != KnowledgeSourceStatus.FAILED || sourceRepository.findOriginalFile(sourceId) == null) {
            throw new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_STATE_INVALID);
        }
        chunkPort.deleteUnpublishedChunks(sourceId);
        source.setStatus(KnowledgeSourceStatus.PROCESSING);
        source.setProcessingToken(null);
        source.setProcessingStartedAt(null);
        source.setErrorMessage(null);
        source.setEmbeddingModel(properties.getEmbeddingModel());
        source.setEmbeddingModelVersion(null);
        log.info("Yêu cầu xử lý lại nguồn tri thức: actorId={}, sourceId={}", actorId, sourceId);
        return response(source);
    }

    @Transactional
    public void deleteSource(Jwt principal, Long sourceId) {
        Long actorId = accessService.requireAcademicAdmin(principal).getId();
        deactivateDuePredecessors();
        KnowledgeSource source = lockSource(sourceId);
        source.setStatus(KnowledgeSourceStatus.DELETED);
        source.setDeleted(true);
        sourceRepository.storeOriginalFile(sourceId, null);
        source.setProcessingToken(null);
        chunkPort.removeSourceVectors(sourceId);
        log.info("Xóa mềm nguồn tri thức và gỡ vector: actorId={}, sourceId={}", actorId, sourceId);
    }

    private KnowledgeSource lockSource(Long sourceId) {
        return sourceRepository
                .findForUpdate(sourceId)
                .filter(source -> !source.isDeleted())
                .orElseThrow(() -> new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_NOT_FOUND));
    }

    private boolean hasNewerSource(Long sourceId) {
        return sourceRepository.existsByPrevSourceIdAndStatusInAndDeletedFalse(
                sourceId,
                List.of(
                        KnowledgeSourceStatus.PROCESSING,
                        KnowledgeSourceStatus.ACTIVE,
                        KnowledgeSourceStatus.INACTIVE));
    }

    private void deactivateDuePredecessors() {
        sourceRepository.deactivateSupersededSources(
                LocalDate.now(clock), LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
    }

    private void validateUploadFile(MultipartFile file) {
        String originalFilename = file.getOriginalFilename();
        if (file.isEmpty() || originalFilename == null) {
            throw new AiAssistantException(ErrorCode.VALIDATION_ERROR);
        }
        String filename = originalFilename.trim().toLowerCase(Locale.ROOT);
        if (filename.length() > 255
                || !(filename.endsWith(".pdf") || filename.endsWith(".docx") || filename.endsWith(".txt"))) {
            throw new AiAssistantException(ErrorCode.INVALID_AI_DOCUMENT);
        }
        if (file.getSize() > properties.getMaxFileSize().toBytes()) {
            throw new AiAssistantException(ErrorCode.AI_DOCUMENT_TOO_LARGE);
        }
    }

    private void rejectDuplicateFile(String fileHash) {
        sourceRepository.findByFileHashAndDeletedFalse(fileHash).ifPresent(existingSource -> {
            throw new DuplicateKnowledgeSourceException(new SourceResponse(
                    existingSource.getId(),
                    existingSource.getTitle(),
                    existingSource.getOriginalFilename(),
                    existingSource.getEffectiveDate()));
        });
    }

    private void validateSourceEffectivePeriod(LocalDate effectiveDate, LocalDate expiryDate) {
        if (expiryDate != null && expiryDate.isBefore(effectiveDate)) {
            throw new AiAssistantException(
                    ErrorCode.VALIDATION_ERROR, "expiryDate", "Ngày hết hiệu lực không được trước ngày hiệu lực");
        }
    }

    private byte[] readOriginalFile(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException exception) {
            throw new AiAssistantException(ErrorCode.INVALID_AI_DOCUMENT);
        }
    }

    private void lockAndValidatePredecessorForUpload(Long previousSourceId) {
        KnowledgeSource previousSource = lockSource(previousSourceId);
        if (previousSource.getStatus() == KnowledgeSourceStatus.PROCESSING
                || previousSource.getStatus() == KnowledgeSourceStatus.FAILED
                || hasNewerSource(previousSource.getId())) {
            throw new AiAssistantException(ErrorCode.KNOWLEDGE_SOURCE_STATE_INVALID);
        }
    }

    private String hashFile(byte[] originalFile) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(originalFile));
        } catch (NoSuchAlgorithmException exception) {
            throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }

    private KnowledgeSourceResponse response(KnowledgeSource source) {
        return new KnowledgeSourceResponse(
                source.getId(),
                source.getUploadedBy(),
                source.getPrevSourceId(),
                source.getTitle(),
                source.getDocumentType(),
                source.getOriginalFilename(),
                source.getUploadedAt(),
                source.getEffectiveDate(),
                source.getExpiryDate(),
                source.getStatus(),
                source.getErrorMessage(),
                source.getEmbeddingModel(),
                source.getEmbeddingModelVersion(),
                chunkPort.countChunks(source.getId()));
    }

    private KnowledgeSource saveProcessingSource(
            Long actorId, UploadKnowledgeSourceRequest request, String fileHash, byte[] originalFile) {
        KnowledgeSource source = sourceRepository.saveAndFlush(KnowledgeSource.builder()
                .uploadedBy(actorId)
                .prevSourceId(request.getPrevSourceId())
                .title(request.getTitle().trim())
                .documentType(request.getDocumentType().trim())
                .originalFilename(Objects.requireNonNull(request.getFile().getOriginalFilename())
                        .trim())
                .fileHash(fileHash)
                .uploadedAt(LocalDateTime.now(clock))
                .effectiveDate(request.getEffectiveDate())
                .expiryDate(request.getExpiryDate())
                .status(KnowledgeSourceStatus.PROCESSING)
                .embeddingModel(properties.getEmbeddingModel())
                .build());
        sourceRepository.storeOriginalFile(source.getId(), originalFile);
        return source;
    }
}

package com.eduhub.curriculum.domain.policy;

import static org.assertj.core.api.Assertions.*;

import com.eduhub.curriculum.application.exception.SubjectException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SubjectCodePolicyTest {
    @ParameterizedTest
    @CsvSource({
        "Cơ sở dữ liệu,237,CSDL0237",
        "Điện tử – Viễn thông 2,1,DTVT0001",
        "Phân tích dữ liệu,238,PTDL0238",
        "Phát triển dữ liệu,239,PTDL0239",
        "Cơ sở dữ liệu,9999,CSDL9999",
        "Cơ sở dữ liệu,10000,CSDL10000",
        "123,237,HP0237"
    })
    void combinesNameInitialsWithTheFullAllocatedSequence(String subjectName, long sequence, String expectedCode) {
        assertThat(SubjectCodePolicy.generateCode(subjectName, sequence)).isEqualTo(expectedCode);
    }

    @Test
    void rejectsMissingOrInvalidAllocatedSequences() {
        for (Long sequence : new Long[] {null, 0L, -1L})
            assertThatThrownBy(() -> SubjectCodePolicy.generateCode("Cơ sở dữ liệu", sequence))
                    .isInstanceOf(SubjectException.class);
    }
}

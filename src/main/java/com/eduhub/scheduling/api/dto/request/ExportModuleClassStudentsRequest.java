package com.eduhub.scheduling.api.dto.request;

import com.eduhub.scheduling.domain.enums.ModuleClassExportColumn;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.HashSet;
import java.util.List;
import lombok.Data;

@Data
public class ExportModuleClassStudentsRequest {
    @NotEmpty
    private List<@NotNull ModuleClassExportColumn> columns = List.of(ModuleClassExportColumn.values());

    public boolean hasRequiredUniqueColumns() {
        return columns != null
                && new HashSet<>(columns).size() == columns.size()
                && columns.contains(ModuleClassExportColumn.STUDENT_CODE)
                && columns.contains(ModuleClassExportColumn.FULL_NAME);
    }
}

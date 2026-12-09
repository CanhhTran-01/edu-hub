-- Chấp nhận cả mã kỳ đã cấp và mã mới, đồng thời giữ ràng buộc mã khớp với tên kỳ.
ALTER TABLE semesters
    DROP CONSTRAINT chk_semesters_code,
    ADD CONSTRAINT chk_semesters_code CHECK (
        regexp_replace(semester_code, '^HK_', 'HK') =
        regexp_replace(semester_name, '^Học kì ([1-9][0-9]*) năm học ([0-9]{4})-([0-9]{4})$', 'HK\1_\2_\3')
    );

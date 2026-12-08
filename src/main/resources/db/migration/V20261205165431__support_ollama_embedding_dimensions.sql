-- Giữ vector, nội dung và ID hiện có để các trích dẫn đã lưu vẫn đọc được.
DROP INDEX knowledge_chunks_embedding_hnsw_idx;

ALTER TABLE knowledge_chunks ALTER COLUMN embedding TYPE vector;

-- CASE bảo vệ phép cast khi cả hai số chiều cùng tồn tại trong bảng.
CREATE INDEX knowledge_chunks_embedding_768_hnsw_idx
    ON knowledge_chunks USING hnsw (
        ((CASE WHEN vector_dims(embedding) = 768 THEN embedding END)::vector(768)) vector_cosine_ops
    )
    WHERE vector_dims(embedding) = 768 AND NOT is_deleted;

CREATE INDEX knowledge_chunks_embedding_1024_hnsw_idx
    ON knowledge_chunks USING hnsw (
        ((CASE WHEN vector_dims(embedding) = 1024 THEN embedding END)::vector(1024)) vector_cosine_ops
    )
    WHERE vector_dims(embedding) = 1024 AND NOT is_deleted;

package com.influencer.upload;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Changelog Liquibase (giống database-migration/changelog/upload) khớp entity: Hibernate validate không lỗi. */
@SpringBootTest(properties = {
        // H2 không có kiểu timestamptz của Postgres → khai domain tương đương
        "spring.datasource.url=jdbc:h2:mem:upload_schema;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;"
                + "INIT=CREATE DOMAIN IF NOT EXISTS timestamptz AS TIMESTAMP WITH TIME ZONE",
        "spring.liquibase.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"})
@ActiveProfiles("test")
class SchemaValidationTest {

    @Test
    void changelogMatchesEntities() {
        // Context khởi động được = schema hợp lệ
    }
}

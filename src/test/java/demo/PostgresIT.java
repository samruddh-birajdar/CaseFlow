package demo;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.springframework.test.context.*;

@Testcontainers
class PostgresIT extends DeskTest {
    @Container static PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:15");
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",pg::getJdbcUrl);
        r.add("spring.datasource.username",pg::getUsername);
        r.add("spring.datasource.password",pg::getPassword);
    }
}

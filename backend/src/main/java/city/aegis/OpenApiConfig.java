package city.aegis;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI aegisApi() {
        return new OpenAPI().info(new Info()
            .title("AEGIS City Operations API")
            .version("1.0")
            .description("Synthetic city operations API backed by Oracle JDBC."));
    }
}

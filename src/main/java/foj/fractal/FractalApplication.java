package foj.fractal;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class FractalApplication {

    // java 17+; firefox
	// # ./mvnw spring-boot:run
    // http://localhost:8080
    // # cd ~/Development/jprofiler13.0.7/bin && ./jprofiler

	public static void main(final String[] args) {
		SpringApplication.run(FractalApplication.class, args);
	}
}

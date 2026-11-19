package dev.seomyeongin.pantry;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PantryChefApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(PantryChefApiApplication.class, args);
	}

}

package dev.seomyeongin.pantry;

import org.springframework.boot.SpringApplication;

public class TestPantryChefApiApplication {

	public static void main(String[] args) {
		SpringApplication.from(PantryChefApiApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}

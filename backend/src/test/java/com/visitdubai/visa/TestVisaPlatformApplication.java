package com.visitdubai.visa;

import org.springframework.boot.SpringApplication;

public class TestVisaPlatformApplication {

	public static void main(String[] args) {
		SpringApplication.from(VisaPlatformApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}

package com.eqima.cashless;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CashlessApplication {

	public static void main(String[] args) {
		SpringApplication.run(CashlessApplication.class, args);
	}

}
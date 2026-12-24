package com.rapnha;

import com.rapnha.account.AccountCommand;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class RapnhaApplication {

	public static void main(String[] args) {
		if (AccountCommand.handles(args)) {
			System.exit(AccountCommand.run(args));
		}
		SpringApplication.run(RapnhaApplication.class, args);
	}

}

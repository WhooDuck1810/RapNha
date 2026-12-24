package com.rapnha.account;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;

import com.rapnha.account.PasswordAccounts.InvalidAccountException;
import com.rapnha.account.PasswordAccounts.PasswordAccount;

import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * Lệnh quản trị tài khoản: {@code java -jar backend.jar account ...}. Chỉ mở kết nối database, không khởi động web
 * server, nên chạy được trong lúc app đang phục vụ.
 */
public final class AccountCommand {

	private static final String USAGE = """
			Cách dùng:
			  account list                  Xem tên các tài khoản
			  account set <tên>             Tạo tài khoản hoặc đổi mật khẩu (hỏi mật khẩu, không hiện khi gõ)
			  account end-session <tên>     Kết thúc phiên đang dùng
			  account delete <tên>          Xoá tài khoản cùng lịch sử xem
			Thêm --stdin sau "account set <tên>" để đọc mật khẩu từ dòng đầu của stdin.
			""";

	private final PasswordAccounts accounts;

	private final ActiveSessions sessions;

	private AccountCommand(PasswordAccounts accounts, ActiveSessions sessions) {
		this.accounts = accounts;
		this.sessions = sessions;
	}

	public static boolean handles(String[] args) {
		return args.length > 0 && args[0].equals("account");
	}

	/** Trả về exit code. */
	public static int run(String[] args) {
		try (ConfigurableApplicationContext context = new SpringApplicationBuilder(Config.class)
			.web(WebApplicationType.NONE)
			.bannerMode(Banner.Mode.OFF)
			.logStartupInfo(false)
			.properties("logging.level.root=warn")
			.run()) {
			AccountCommand command = new AccountCommand(context.getBean(PasswordAccounts.class),
					context.getBean(ActiveSessions.class));
			return command.execute(Arrays.asList(args).subList(1, args.length));
		}
	}

	private int execute(List<String> args) {
		try {
			switch (args.isEmpty() ? "" : args.getFirst()) {
				case "list" -> accounts.names().forEach(System.out::println);
				case "set" -> set(name(args), args.contains("--stdin"));
				case "end-session" -> {
					sessions.endAll(require(name(args)).id());
					System.out.println("Đã kết thúc phiên của " + name(args) + ".");
				}
				case "delete" -> {
					accounts.delete(name(args));
					System.out.println("Đã xoá tài khoản " + name(args) + ".");
				}
				default -> throw new InvalidAccountException(USAGE);
			}
			return 0;
		}
		catch (InvalidAccountException ex) {
			System.err.println(ex.getMessage());
			return 1;
		}
	}

	private void set(String name, boolean fromStdin) {
		accounts.setPassword(name, fromStdin ? readLine() : askTwice(name));
		// Ai đang dùng mật khẩu cũ thì phải đăng nhập lại
		sessions.endAll(require(name).id());
		System.out.println("Đã đặt mật khẩu cho " + name + ".");
	}

	private PasswordAccount require(String name) {
		return accounts.find(name).orElseThrow(() -> new InvalidAccountException("Không có tài khoản này."));
	}

	private static String name(List<String> args) {
		if (args.size() < 2) {
			throw new InvalidAccountException(USAGE);
		}
		return PasswordAccounts.normalize(args.get(1));
	}

	private static String askTwice(String name) {
		Console console = System.console();
		if (console == null) {
			throw new InvalidAccountException("Cần chạy trong terminal để nhập mật khẩu (docker exec cần -it).");
		}
		char[] first = console.readPassword("Mật khẩu mới cho %s: ", name);
		char[] second = console.readPassword("Nhập lại: ");
		if (first == null || !Arrays.equals(first, second)) {
			throw new InvalidAccountException("Hai lần nhập không giống nhau.");
		}
		return new String(first);
	}

	private static String readLine() {
		try {
			String line = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
			return line == null ? "" : line;
		}
		catch (IOException ex) {
			throw new InvalidAccountException("Không đọc được mật khẩu.");
		}
	}

	/** Không có @Configuration, để ứng dụng chính không quét phải. */
	@Import({ PasswordAccounts.class, ActiveSessions.class })
	@EnableConfigurationProperties(PrivateModeProperties.class)
	@ImportAutoConfiguration({ DataSourceAutoConfiguration.class, JdbcTemplateAutoConfiguration.class,
			JdbcClientAutoConfiguration.class, FlywayAutoConfiguration.class })
	static class Config {

		@Bean
		Clock clock() {
			return Clock.systemUTC();
		}

	}

}

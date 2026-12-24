package com.rapnha.account;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lớp chặn IP cuối cùng, phòng khi firewall hoặc proxy phía trước bị cấu hình sai. Người ngoài danh sách nhận 404 như
 * thể không có app nào ở đây. Danh sách trống nghĩa là không giới hạn.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
class AllowedIpFilter extends OncePerRequestFilter {

	private final List<IpAddressMatcher> allowed;

	/** Health check của container gọi từ chính máy này. */
	private final List<IpAddressMatcher> loopback = List.of(new IpAddressMatcher("127.0.0.0/8"),
			new IpAddressMatcher("::1"));

	AllowedIpFilter(PrivateModeProperties properties) {
		this.allowed = properties.allowedIps().stream().map(IpAddressMatcher::new).toList();
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String ip = request.getRemoteAddr();
		if (allowed.isEmpty() || matches(allowed, ip) || matches(loopback, ip)) {
			chain.doFilter(request, response);
		}
		else {
			response.setStatus(HttpServletResponse.SC_NOT_FOUND);
		}
	}

	private static boolean matches(List<IpAddressMatcher> matchers, String ip) {
		return matchers.stream().anyMatch((matcher) -> matcher.matches(ip));
	}

}

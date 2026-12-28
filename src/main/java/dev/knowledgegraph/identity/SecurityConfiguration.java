package dev.knowledgegraph.identity;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.ott.InMemoryOneTimeTokenService;
import org.springframework.security.authentication.ott.OneTimeTokenService;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Configuration
class SecurityConfiguration {

    static final String OWNER = "owner";
    static final String LOGIN = "/login/ott";

    private static final String PAGE_POLICY = "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline';"
            + " connect-src 'self'; img-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'";

    /** 브라우저가 여는 화면. 기기 토큰으로 받은 일회용 링크로 로그인하고 쿠키로 기억한다. */
    @Bean
    @Order(1)
    SecurityFilterChain pageFilterChain(HttpSecurity http, OneTimeTokenService links) throws Exception {
        return http
                .securityMatcher("/learning/**", LOGIN, "/default-ui.css")
                .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
                .oneTimeTokenLogin(login -> login
                        .tokenService(links)
                        .defaultSubmitPageUrl(LOGIN)
                        .loginProcessingUrl(LOGIN)
                        .defaultSuccessUrl("/learning", true)
                        .failureHandler((request, response, e) ->
                                refuse(response, "링크가 만료됐거나 이미 쓴 링크입니다. Mac에서 kg learning open을 다시 실행해 주세요."))
                        // 링크는 LoginLinkController만 만든다. 이 주소는 위의 securityMatcher에 없어 불리지 않는다
                        .tokenGenerationSuccessHandler((request, response, token) ->
                                response.sendError(HttpServletResponse.SC_NOT_FOUND)))
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, e) ->
                        refuse(response, "로그인이 필요합니다. Mac에서 kg learning open을 실행해 주세요.")))
                .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(PAGE_POLICY)))
                .build();
    }

    /** 토큰은 쿠키가 아니라 Authorization 헤더로만 받으므로 CSRF 토큰과 세션을 쓰지 않는다. */
    @Bean
    @Order(2)
    SecurityFilterChain securityFilterChain(HttpSecurity http, @Value("${device.token}") String token) throws Exception {
        return http
                .authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
                .addFilterBefore(new DeviceTokenFilter(token), AuthorizationFilter.class)
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .build();
    }

    /** 링크는 5분 동안 한 번만 쓸 수 있다. 서버를 다시 켜면 모두 사라진다. */
    @Bean
    OneTimeTokenService oneTimeTokenService() {
        return new InMemoryOneTimeTokenService();
    }

    /** 사용자는 한 명이고 비밀번호가 없다. 일회용 링크로만 로그인한다. */
    @Bean
    UserDetailsService userDetailsService() {
        return new InMemoryUserDetailsManager(User.withUsername(OWNER).password("").build());
    }

    private static void refuse(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.TEXT_PLAIN_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(message);
    }
}

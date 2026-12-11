package pos.pos.integration.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pos.pos.auth.entity.UserSession;
import pos.pos.auth.repository.AuthLoginAttemptRepository;
import pos.pos.auth.repository.UserSessionRepository;
import pos.pos.security.service.PasswordService;
import pos.pos.support.TestJwtKeySupport;
import pos.pos.support.TestPostgresContainerSupport;
import pos.pos.user.entity.User;
import pos.pos.user.repository.UserRepository;
import pos.pos.user.repository.UserRoleRepository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
@DisplayName("Web auth integration test")
class WebAuthIntegrationTest {

    private static final String SCHEMA = "web_auth_" + UUID.randomUUID().toString().replace("-", "");
    private static final String ACCESS_COOKIE_NAME = "access-token";
    private static final String REFRESH_COOKIE_NAME = "refreshToken";
    private static final String DEFAULT_PASSWORD = "StrongPass123!";
    private static final String WRONG_PASSWORD = "WrongPass123!";
    private static final String INVALID_CREDENTIALS_MESSAGE = "Wrong username or password.";
    private static final String LOCKED_MESSAGE = "Too many wrong passwords.";
    private static final String NETWORK_PAUSED_MESSAGE = "Many wrong tries on this network.";
    private static final String ACCOUNT_OFF_MESSAGE = "Your account is switched off. Ask your manager.";
    private static final String EMAIL_NOT_CONFIRMED_MESSAGE = "Your email isn't confirmed yet. Use the link in the email we sent you, or ask your manager.";
    private static final String INVALID_REFRESH_TOKEN_MESSAGE = "Invalid refresh token";

    @DynamicPropertySource
    static void registerProdProperties(DynamicPropertyRegistry registry) {
        TestPostgresContainerSupport.registerProdDatabaseProperties(registry, SCHEMA);
        TestJwtKeySupport.registerJwtProperties(registry);
        registry.add("REFRESH_TOKEN_PEPPER", () -> "web-auth-refresh-token-pepper-0123456789");
        registry.add("PASSWORD_RESET_TOKEN_PEPPER", () -> "web-auth-password-reset-pepper-value");
        registry.add("EMAIL_VERIFICATION_TOKEN_PEPPER", () -> "web-auth-email-verification-pepper");
        registry.add("SMS_CODE_PEPPER", () -> "web-auth-sms-code-pepper-value");
        registry.add("MAIL_HOST", () -> "localhost");
        registry.add("MAIL_PORT", () -> "2525");
        registry.add("MAIL_USERNAME", () -> "integration");
        registry.add("MAIL_PASSWORD", () -> "integration");
        registry.add("MAIL_FROM", () -> "no-reply@pos.example");
        registry.add("FRONTEND_BASE_URL", () -> "https://app.pos.example");
        registry.add("FRONTEND_DEFAULT_LINK_TARGET", () -> "UNIVERSAL");
        registry.add("TRUSTED_PROXIES", () -> "127.0.0.1,::1");
        registry.add("COOKIE_DOMAIN", () -> "pos.example");
        registry.add("BOOTSTRAP_SUPER_ADMIN_ENABLED", () -> "false");
        registry.add("SMS_DELIVERY_MODE", () -> "LOG_ONLY");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private UserSessionRepository userSessionRepository;

    @Autowired
    private AuthLoginAttemptRepository authLoginAttemptRepository;

    @Autowired
    private PasswordService passwordService;

    @MockBean
    private JavaMailSender javaMailSender;

    private final AtomicInteger userSequence = new AtomicInteger(1);
    private final AtomicInteger ipSequence = new AtomicInteger(10);

    @BeforeEach
    void resetState() {
        doNothing().when(javaMailSender).send(any(org.springframework.mail.SimpleMailMessage.class));
        authLoginAttemptRepository.deleteAllInBatch();
        userSessionRepository.deleteAllInBatch();
        userRoleRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("AUTH-001 POST /auth/web/login logs in with valid email + password")
    void auth001LoginWithValidEmailAndPassword() throws Exception {
        User user = createVerifiedUser("auth001");
        String ip = nextIp();

        MvcResult result = webLogin(user.getEmail(), DEFAULT_PASSWORD, ip, "AUTH-001", status().isOk());

        JsonNode body = bodyOf(result);
        assertThat(body.get("accessToken")).isNull();
        assertThat(body.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(body.get("user").get("email").asText()).isEqualTo(user.getEmail());
        assertAccessCookieIssued(result);
        assertRefreshCookieIssued(result);
        assertThat(activeSessionsFor(user)).hasSize(1);
    }

    @Test
    @DisplayName("AUTH-002 POST /auth/web/login logs in with valid username + password")
    void auth002LoginWithValidUsernameAndPassword() throws Exception {
        User user = createVerifiedUser("auth002");
        String ip = nextIp();

        MvcResult result = webLogin(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-002", status().isOk());

        JsonNode body = bodyOf(result);
        assertThat(body.get("accessToken")).isNull();
        assertThat(body.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(body.get("user").get("username").asText()).isEqualTo(user.getUsername());
        assertAccessCookieIssued(result);
        assertRefreshCookieIssued(result);
        assertThat(activeSessionsFor(user)).hasSize(1);
    }

    @Test
    @DisplayName("AUTH-003 POST /auth/web/login rejects wrong password")
    void auth003RejectsWrongPassword() throws Exception {
        User user = createVerifiedUser("auth003");
        String ip = nextIp();

        MvcResult result = webLogin(user.getUsername(), WRONG_PASSWORD, ip, "AUTH-003", status().isUnauthorized());

        assertThat(bodyOf(result).get("message").asText()).isEqualTo(INVALID_CREDENTIALS_MESSAGE);
        assertThat(bodyOf(result).get("code").asText()).isEqualTo("WRONG_CREDENTIALS");
        User reloaded = userRepository.findById(user.getId()).orElseThrow();
        assertThat(reloaded.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(activeSessionsFor(user)).isEmpty();
    }

    @Test
    @DisplayName("AUTH-004 POST /auth/web/login tells a switched-off account only after the right password; a deleted one is unknown")
    void auth004RejectsInactiveOrDeletedUser() throws Exception {
        User inactiveUser = createUser("auth004-inactive", false, true, null, "INACTIVE");
        User deletedUser = createUser("auth004-deleted", true, true, OffsetDateTime.now(ZoneOffset.UTC), "ACTIVE");
        String ip = nextIp();

        MvcResult inactiveWrong = webLogin(inactiveUser.getUsername(), WRONG_PASSWORD, ip, "AUTH-004-inactive-wrong", status().isUnauthorized());
        MvcResult inactiveResult = webLogin(
                inactiveUser.getUsername(),
                DEFAULT_PASSWORD,
                ip,
                "AUTH-004-inactive",
                status().isForbidden()
        );
        MvcResult deletedResult = webLogin(
                deletedUser.getEmail(),
                DEFAULT_PASSWORD,
                ip,
                "AUTH-004-deleted",
                status().isUnauthorized()
        );

        assertThat(bodyOf(inactiveWrong).get("code").asText()).isEqualTo("WRONG_CREDENTIALS");
        assertThat(bodyOf(inactiveResult).get("message").asText()).isEqualTo(ACCOUNT_OFF_MESSAGE);
        assertThat(bodyOf(inactiveResult).get("code").asText()).isEqualTo("ACCOUNT_OFF");
        assertThat(bodyOf(deletedResult).get("message").asText()).isEqualTo(INVALID_CREDENTIALS_MESSAGE);
        assertThat(activeSessionsFor(inactiveUser)).isEmpty();
        assertThat(activeSessionsFor(deletedUser)).isEmpty();
    }

    @Test
    @DisplayName("AUTH-005 POST /auth/web/login tells an unconfirmed email only after the right password")
    void auth005RejectsUserWithUnverifiedEmail() throws Exception {
        User user = createUser("auth005", true, false, null, "ACTIVE");
        String ip = nextIp();

        MvcResult result = webLogin(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-005", status().isForbidden());

        assertThat(bodyOf(result).get("message").asText()).isEqualTo(EMAIL_NOT_CONFIRMED_MESSAGE);
        assertThat(bodyOf(result).get("code").asText()).isEqualTo("EMAIL_NOT_CONFIRMED");
        assertThat(activeSessionsFor(user)).isEmpty();
    }

    @Test
    @DisplayName("AUTH-006 POST /auth/web/login locks the account on the 8th wrong password and keeps it locked for the right one")
    void auth006LocksAccountAfterMaxFailedAttempts() throws Exception {
        User user = createVerifiedUser("auth006");
        String ip = nextIp();

        for (int attempt = 0; attempt < 7; attempt++) {
            webLogin(user.getUsername(), WRONG_PASSWORD, ip, "AUTH-006", status().isUnauthorized());
        }
        MvcResult lockingResult = webLogin(user.getUsername(), WRONG_PASSWORD, ip, "AUTH-006", status().isLocked());
        assertThat(bodyOf(lockingResult).get("code").asText()).isEqualTo("ACCOUNT_LOCKED");
        assertThat(bodyOf(lockingResult).hasNonNull("lockedUntil")).isTrue();

        User lockedUser = userRepository.findById(user.getId()).orElseThrow();
        assertThat(lockedUser.getFailedLoginAttempts()).isEqualTo(8);
        assertThat(lockedUser.getLockedUntil()).isNotNull();
        assertThat(lockedUser.getLockedUntil()).isAfter(OffsetDateTime.now(ZoneOffset.UTC));

        MvcResult lockedResult = webLogin(
                user.getUsername(),
                DEFAULT_PASSWORD,
                ip,
                "AUTH-006-locked",
                status().isLocked()
        );

        assertThat(bodyOf(lockedResult).get("message").asText()).isEqualTo(LOCKED_MESSAGE);
        assertThat(activeSessionsFor(user)).isEmpty();
    }

    @Test
    @DisplayName("AUTH-007 POST /auth/web/login locks a username nobody has exactly like a real one")
    void auth007RateLimitsByIdentifier() throws Exception {
        String ip = nextIp();
        String nobody = "nobody-" + UUID.randomUUID().toString().substring(0, 8);

        for (int attempt = 0; attempt < 7; attempt++) {
            webLogin(nobody, WRONG_PASSWORD, ip, "AUTH-007", status().isUnauthorized());
        }
        MvcResult lockedResult = webLogin(nobody, WRONG_PASSWORD, ip, "AUTH-007-lock", status().isLocked());

        assertThat(bodyOf(lockedResult).get("message").asText()).isEqualTo(LOCKED_MESSAGE);
        assertThat(bodyOf(lockedResult).get("code").asText()).isEqualTo("ACCOUNT_LOCKED");
    }

    @Test
    @DisplayName("AUTH-008 POST /auth/web/login pauses a network address after 200 wrong passwords within 15 minutes")
    void auth008RateLimitsByIp() throws Exception {
        String ip = nextIp();
        OffsetDateTime minuteAgo = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1);
        List<pos.pos.auth.entity.AuthLoginAttempt> wrongTries = new java.util.ArrayList<>();
        for (int attempt = 0; attempt < 200; attempt++) {
            wrongTries.add(pos.pos.auth.entity.AuthLoginAttempt.builder()
                    .identifier("missing-" + attempt + "@pos.example")
                    .ipAddress(ip)
                    .success(false)
                    .failureReason(pos.pos.auth.enums.LoginFailureReason.INVALID_CREDENTIALS)
                    .attemptedAt(minuteAgo)
                    .build());
        }
        authLoginAttemptRepository.saveAll(wrongTries);

        MvcResult pausedResult = webLogin(
                "missing-final@pos.example",
                WRONG_PASSWORD,
                ip,
                "AUTH-008-rate-limit",
                status().isTooManyRequests()
        );

        assertThat(bodyOf(pausedResult).get("message").asText()).isEqualTo(NETWORK_PAUSED_MESSAGE);
        assertThat(bodyOf(pausedResult).get("code").asText()).isEqualTo("NETWORK_PAUSED");

        // Another address is not affected.
        webLogin("missing-other@pos.example", WRONG_PASSWORD, nextIp(), "AUTH-008-other", status().isUnauthorized());
    }

    @Test
    @DisplayName("AUTH-009 at 5 devices sign-in asks which one to sign out, then signs it out and signs in")
    void auth009AsksWhichDeviceToSignOutAtTheSessionLimit() throws Exception {
        User user = createVerifiedUser("auth009");
        String ip = nextIp();

        String firstRefreshToken = loginAndExtractRefreshToken(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-009-1");
        String latestRefreshToken = null;
        for (int i = 2; i <= 5; i++) {
            Thread.sleep(20);
            latestRefreshToken = loginAndExtractRefreshToken(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-009-" + i);
        }
        assertThat(activeSessionsFor(user)).hasSize(5);

        // The 6th: refused with the devices, the one unused longest first; nothing is signed out yet.
        MvcResult refused = webLogin(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-009-6", status().isConflict());
        com.fasterxml.jackson.databind.JsonNode answer = objectMapper.readTree(refused.getResponse().getContentAsString());
        assertThat(answer.path("code").asText()).isEqualTo("TOO_MANY_DEVICES");
        assertThat(answer.path("devices")).hasSize(5);
        assertThat(activeSessionsFor(user)).hasSize(5);
        String oldestId = answer.path("devices").get(0).path("id").asText();

        // Again with the oldest chosen: it's signed out (SESSION_LIMIT) and the sign-in goes through.
        mockMvc.perform(post("/auth/web/login")
                        .with(client(ip, "AUTH-009-6b"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", user.getUsername(),
                                "password", DEFAULT_PASSWORD,
                                "signOutSessionId", oldestId
                        ))))
                .andExpect(status().isOk());
        assertThat(activeSessionsFor(user)).hasSize(5);
        assertThat(sessionsFor(user))
                .filteredOn(UserSession::isRevoked)
                .singleElement()
                .satisfies(session -> {
                    assertThat(session.getId().toString()).isEqualTo(oldestId);
                    assertThat(session.getRevokedReason()).isEqualTo("SESSION_LIMIT");
                });

        MvcResult revokedRefreshResult = webRefresh(
                firstRefreshToken,
                ip,
                "AUTH-009-refresh-oldest",
                status().isUnauthorized()
        );
        assertAccessCookieCleared(revokedRefreshResult);
        assertRefreshCookieCleared(revokedRefreshResult);

        MvcResult latestRefreshResult = webRefresh(
                latestRefreshToken,
                ip,
                "AUTH-009-refresh-current",
                status().isOk()
        );
        assertThat(extractCookieValue(latestRefreshResult, ACCESS_COOKIE_NAME)).isNotBlank();
        assertAccessCookieIssued(latestRefreshResult);
        assertRefreshCookieIssued(latestRefreshResult);
    }

    @Test
    @DisplayName("AUTH-010 POST /auth/web/refresh succeeds with valid refresh cookie and rotates tokens")
    void auth010RefreshSucceedsAndRotatesTokens() throws Exception {
        User user = createVerifiedUser("auth010");
        String ip = nextIp();

        MvcResult loginResult = webLogin(user.getEmail(), DEFAULT_PASSWORD, ip, "AUTH-010-login", status().isOk());
        String firstAccessToken = extractCookieValue(loginResult, ACCESS_COOKIE_NAME);
        String firstRefreshToken = extractCookieValue(loginResult, REFRESH_COOKIE_NAME);

        MvcResult refreshResult = webRefresh(firstRefreshToken, ip, "AUTH-010-refresh", status().isOk());

        JsonNode body = bodyOf(refreshResult);
        String rotatedAccessToken = extractCookieValue(refreshResult, ACCESS_COOKIE_NAME);
        String rotatedRefreshToken = extractCookieValue(refreshResult, REFRESH_COOKIE_NAME);
        assertThat(body.get("accessToken")).isNull();
        assertThat(rotatedAccessToken).isNotEqualTo(firstAccessToken);
        assertThat(rotatedRefreshToken).isNotEqualTo(firstRefreshToken);
        assertAccessCookieIssued(refreshResult);
        assertRefreshCookieIssued(refreshResult);
        assertThat(activeSessionsFor(user)).hasSize(1);
    }

    @Test
    @DisplayName("AUTH-011 POST /auth/web/refresh rejects missing refresh cookie")
    void auth011RefreshRejectsMissingCookie() throws Exception {
        String ip = nextIp();

        MvcResult result = webRefresh(null, ip, "AUTH-011", status().isUnauthorized());

        assertThat(bodyOf(result).get("message").asText()).isEqualTo(INVALID_REFRESH_TOKEN_MESSAGE);
        assertAccessCookieCleared(result);
        assertRefreshCookieCleared(result);
    }

    @Test
    @DisplayName("AUTH-012 POST /auth/web/refresh rejects invalid refresh token and clears cookie")
    void auth012RefreshRejectsInvalidTokenAndClearsCookie() throws Exception {
        String ip = nextIp();

        MvcResult result = webRefresh("not-a-refresh-token", ip, "AUTH-012-invalid", status().isUnauthorized());

        assertThat(bodyOf(result).get("message").asText()).isEqualTo(INVALID_REFRESH_TOKEN_MESSAGE);
        assertAccessCookieCleared(result);
        assertRefreshCookieCleared(result);
    }

    @Test
    @DisplayName("AUTH-012 POST /auth/web/refresh rejects reused refresh token and clears cookie")
    void auth012RefreshRejectsReusedTokenAndClearsCookie() throws Exception {
        User user = createVerifiedUser("auth012-reused");
        String ip = nextIp();

        MvcResult loginResult = webLogin(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-012-reused-login", status().isOk());
        String firstRefreshToken = extractCookieValue(loginResult, REFRESH_COOKIE_NAME);

        MvcResult rotatedResult = webRefresh(
                firstRefreshToken,
                ip,
                "AUTH-012-reused-refresh",
                status().isOk()
        );
        String rotatedRefreshToken = extractCookieValue(rotatedResult, REFRESH_COOKIE_NAME);
        // The replaced token stays good for a few minutes only while its successor is unused (V150): using the new one
        // first makes the old one a reuse.
        webRefresh(rotatedRefreshToken, ip, "AUTH-012-reused-next", status().isOk());

        MvcResult reusedResult = webRefresh(
                firstRefreshToken,
                ip,
                "AUTH-012-reused-old-token",
                status().isUnauthorized()
        );

        assertThat(bodyOf(reusedResult).get("message").asText()).isEqualTo(INVALID_REFRESH_TOKEN_MESSAGE);
        assertAccessCookieCleared(reusedResult);
        assertRefreshCookieCleared(reusedResult);
        assertThat(rotatedRefreshToken).isNotEqualTo(firstRefreshToken);
    }

    @Test
    @DisplayName("AUTH-012 POST /auth/web/refresh rejects expired refresh token and clears cookie")
    void auth012RefreshRejectsExpiredTokenAndClearsCookie() throws Exception {
        User user = createVerifiedUser("auth012-expired");
        String ip = nextIp();

        MvcResult loginResult = webLogin(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-012-expired-login", status().isOk());
        String refreshToken = extractCookieValue(loginResult, REFRESH_COOKIE_NAME);

        UserSession session = sessionsFor(user).getFirst();
        session.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));
        userSessionRepository.save(session);

        MvcResult expiredResult = webRefresh(refreshToken, ip, "AUTH-012-expired-refresh", status().isUnauthorized());

        assertThat(bodyOf(expiredResult).get("message").asText()).isEqualTo(INVALID_REFRESH_TOKEN_MESSAGE);
        assertAccessCookieCleared(expiredResult);
        assertRefreshCookieCleared(expiredResult);
        UserSession expiredSession = userSessionRepository.findById(session.getId()).orElseThrow();
        assertThat(expiredSession.isRevoked()).isTrue();
        assertThat(expiredSession.getRevokedReason()).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("AUTH-013 POST /auth/web/logout revokes current session and clears cookie")
    void auth013LogoutRevokesCurrentSessionAndClearsCookie() throws Exception {
        User user = createVerifiedUser("auth013");
        String ip = nextIp();

        MvcResult loginResult = webLogin(user.getEmail(), DEFAULT_PASSWORD, ip, "AUTH-013-login", status().isOk());
        String refreshToken = extractCookieValue(loginResult, REFRESH_COOKIE_NAME);
        UserSession session = sessionsFor(user).getFirst();

        MvcResult logoutResult = webLogout(refreshToken, ip, "AUTH-013-logout", status().isNoContent());

        assertAccessCookieCleared(logoutResult);
        assertRefreshCookieCleared(logoutResult);
        UserSession revokedSession = userSessionRepository.findById(session.getId()).orElseThrow();
        assertThat(revokedSession.isRevoked()).isTrue();
        assertThat(revokedSession.getRevokedReason()).isEqualTo("LOGOUT");

        MvcResult refreshAfterLogout = webRefresh(
                refreshToken,
                ip,
                "AUTH-013-refresh-after-logout",
                status().isUnauthorized()
        );
        assertAccessCookieCleared(refreshAfterLogout);
        assertRefreshCookieCleared(refreshAfterLogout);
    }

    @Test
    @DisplayName("AUTH-014 POST /auth/web/logout safely no-ops with invalid or missing refresh cookie")
    void auth014LogoutNoOpsWithInvalidOrMissingCookie() throws Exception {
        String ip = nextIp();

        MvcResult missingCookieResult = webLogout(null, ip, "AUTH-014-missing", status().isNoContent());
        MvcResult invalidCookieResult = webLogout("not-a-refresh-token", ip, "AUTH-014-invalid", status().isNoContent());

        assertAccessCookieCleared(missingCookieResult);
        assertRefreshCookieCleared(missingCookieResult);
        assertAccessCookieCleared(invalidCookieResult);
        assertRefreshCookieCleared(invalidCookieResult);
    }

    @Test
    @DisplayName("AUTH-015 POST /auth/web/logout-all revokes all sessions for current user and clears cookie")
    void auth015LogoutAllRevokesAllSessionsAndClearsCookie() throws Exception {
        User user = createVerifiedUser("auth015");
        String ip = nextIp();

        String firstRefreshToken = loginAndExtractRefreshToken(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-015-1");
        String secondRefreshToken = loginAndExtractRefreshToken(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-015-2");
        String thirdRefreshToken = loginAndExtractRefreshToken(user.getUsername(), DEFAULT_PASSWORD, ip, "AUTH-015-3");

        MvcResult logoutAllResult = webLogoutAll(secondRefreshToken, ip, "AUTH-015-logout-all", status().isNoContent());

        assertAccessCookieCleared(logoutAllResult);
        assertRefreshCookieCleared(logoutAllResult);
        assertThat(activeSessionsFor(user)).isEmpty();
        assertThat(sessionsFor(user))
                .allSatisfy(session -> {
                    assertThat(session.isRevoked()).isTrue();
                    assertThat(session.getRevokedReason()).isEqualTo("LOGOUT_ALL");
                });

        MvcResult firstRefreshResult = webRefresh(
                firstRefreshToken,
                ip,
                "AUTH-015-refresh-first",
                status().isUnauthorized()
        );
        MvcResult secondRefreshResult = webRefresh(
                secondRefreshToken,
                ip,
                "AUTH-015-refresh-second",
                status().isUnauthorized()
        );
        MvcResult thirdRefreshResult = webRefresh(
                thirdRefreshToken,
                ip,
                "AUTH-015-refresh-third",
                status().isUnauthorized()
        );

        assertAccessCookieCleared(firstRefreshResult);
        assertRefreshCookieCleared(firstRefreshResult);
        assertAccessCookieCleared(secondRefreshResult);
        assertRefreshCookieCleared(secondRefreshResult);
        assertAccessCookieCleared(thirdRefreshResult);
        assertRefreshCookieCleared(thirdRefreshResult);
    }

    private User createVerifiedUser(String label) {
        return createUser(label, true, true, null, "ACTIVE");
    }

    private User createUser(
            String label,
            boolean active,
            boolean emailVerified,
            OffsetDateTime deletedAt,
            String status
    ) {
        String suffix = label + "-" + userSequence.getAndIncrement();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        return userRepository.save(User.builder()
                .email("user." + suffix + "@pos.example")
                .username("user." + suffix)
                .passwordHash(passwordService.hash(DEFAULT_PASSWORD))
                .firstName("Auth")
                .lastName("User")
                .status(status)
                .isActive(active)
                .emailVerified(emailVerified)
                .emailVerifiedAt(emailVerified ? now : null)
                .deletedAt(deletedAt)
                .build());
    }

    private String loginAndExtractRefreshToken(String identifier, String password, String ip, String userAgent)
            throws Exception {
        MvcResult result = webLogin(identifier, password, ip, userAgent, status().isOk());
        return extractCookieValue(result, REFRESH_COOKIE_NAME);
    }

    private MvcResult webLogin(
            String identifier,
            String password,
            String ip,
            String userAgent,
            ResultMatcher expectedStatus
    ) throws Exception {
        return mockMvc.perform(post("/auth/web/login")
                        .with(client(ip, userAgent))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", identifier,
                                "password", password
                        ))))
                .andExpect(expectedStatus)
                .andReturn();
    }

    private MvcResult webRefresh(
            String refreshToken,
            String ip,
            String userAgent,
            ResultMatcher expectedStatus
    ) throws Exception {
        var request = post("/auth/web/refresh")
                .with(client(ip, userAgent));

        if (refreshToken != null) {
            request.cookie(refreshCookie(refreshToken));
        }

        return mockMvc.perform(request)
                .andExpect(expectedStatus)
                .andReturn();
    }

    private MvcResult webLogout(
            String refreshToken,
            String ip,
            String userAgent,
            ResultMatcher expectedStatus
    ) throws Exception {
        var request = post("/auth/web/logout")
                .with(client(ip, userAgent));

        if (refreshToken != null) {
            request.cookie(refreshCookie(refreshToken));
        }

        return mockMvc.perform(request)
                .andExpect(expectedStatus)
                .andReturn();
    }

    private MvcResult webLogoutAll(
            String refreshToken,
            String ip,
            String userAgent,
            ResultMatcher expectedStatus
    ) throws Exception {
        var request = post("/auth/web/logout-all")
                .with(client(ip, userAgent));

        if (refreshToken != null) {
            request.cookie(refreshCookie(refreshToken));
        }

        return mockMvc.perform(request)
                .andExpect(expectedStatus)
                .andReturn();
    }

    private RequestPostProcessor client(String ip, String userAgent) {
        return request -> {
            request.setRemoteAddr("127.0.0.1");
            request.addHeader("X-Forwarded-For", ip);
            request.addHeader(HttpHeaders.USER_AGENT, userAgent);
            return request;
        };
    }

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private MockCookie refreshCookie(String refreshToken) {
        return new MockCookie(REFRESH_COOKIE_NAME, refreshToken);
    }

    private String extractCookieValue(MvcResult result, String cookieName) {
        String prefix = cookieName + "=";
        return result.getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(header -> header.contains(prefix))
                .findFirst()
                .map(header -> {
                    int start = header.indexOf(prefix) + prefix.length();
                    int end = header.indexOf(';', start);
                    return end >= 0 ? header.substring(start, end) : header.substring(start);
                })
                .orElseThrow();
    }

    private void assertAccessCookieIssued(MvcResult result) {
        assertCookie(result, ACCESS_COOKIE_NAME, "/", false);
    }

    private void assertAccessCookieCleared(MvcResult result) {
        assertCookie(result, ACCESS_COOKIE_NAME, "/", true);
    }

    private void assertRefreshCookieIssued(MvcResult result) {
        assertCookie(result, REFRESH_COOKIE_NAME, "/auth/web", false);
    }

    private void assertRefreshCookieCleared(MvcResult result) {
        assertCookie(result, REFRESH_COOKIE_NAME, "/auth/web", true);
    }

    private void assertCookie(MvcResult result, String cookieName, String path, boolean cleared) {
        String cookieHeader = extractCookieHeader(result, cookieName);
        assertThat(cookieHeader).contains(cookieName + "=");
        assertThat(cookieHeader).contains("Path=" + path);
        assertThat(cookieHeader).contains("HttpOnly");
        assertThat(cookieHeader).contains("Secure");
        assertThat(cookieHeader).contains("SameSite=Strict");
        assertThat(cookieHeader).contains("Domain=pos.example");

        if (cleared) {
            assertThat(cookieHeader).contains("Max-Age=0");
        }
    }

    private String extractCookieHeader(MvcResult result, String cookieName) {
        String prefix = cookieName + "=";
        return result.getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(header -> header.contains(prefix))
                .findFirst()
                .orElseThrow();
    }

    private List<UserSession> sessionsFor(User user) {
        return userSessionRepository.findAll().stream()
                .filter(session -> session.getUserId().equals(user.getId()))
                .toList();
    }

    private List<UserSession> activeSessionsFor(User user) {
        return userSessionRepository.findActiveSessionsByUserId(user.getId(), OffsetDateTime.now(ZoneOffset.UTC));
    }

    private String nextIp() {
        return "198.51.100." + ipSequence.getAndIncrement();
    }
}

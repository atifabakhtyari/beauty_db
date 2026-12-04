
package com.beautybooking.beauty_booking.support;

import com.beautybooking.beauty_booking.security.JwtService;
import com.beautybooking.beauty_booking.service.PasswordResetRateLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base class for integration tests.
 *
 * Every test runs inside a transaction that is rolled back, so the isolated
 * PostgreSQL test database is never polluted. Uploaded files are written to
 * target/test-uploads and removed after each test.
 *
 * Testcontainers cannot be used in this environment (no Docker); the isolated
 * booking_db_test database is the documented alternative.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public abstract class IntegrationTestSupport {

    protected static final MediaType JSON = MediaType.APPLICATION_JSON;
    protected static final String PASSWORD = "Password123!";

    @Autowired
    protected MockMvc mockMvc;

    // Spring Boot 4 uses Jackson 3 for HTTP message conversion, so there is no
    // auto-configured com.fasterxml.jackson.databind.ObjectMapper bean.
    // Tests only need to build/parse simple JSON payloads, so a local Jackson 2
    // instance is sufficient and avoids coupling to the runtime converter.
    protected final ObjectMapper objectMapper =
            new ObjectMapper().findAndRegisterModules();

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected PasswordResetRateLimiter rateLimiter;

    @Autowired
    protected JwtService jwtService;

    @PersistenceContext
    protected EntityManager entityManager;

    /**
     * Flushes pending JPA changes and clears the shared persistence context.
     * Tests run inside one transaction, so without this a later request or a
     * JdbcTemplate assertion can observe stale managed entities.
     */
    protected void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    @MockitoBean
    protected JavaMailSender mailSender;

    protected final BCryptPasswordEncoder passwordEncoder =
            new BCryptPasswordEncoder(4);

    protected final List<MimeMessage> sentMessages =
            new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUpMailCaptureAndRateLimiter() throws Exception {

        sentMessages.clear();
        rateLimiter.reset();

        when(mailSender.createMimeMessage()).thenAnswer(
                invocation -> new MimeMessage(
                        Session.getInstance(new Properties())
                )
        );

        doAnswer(invocation -> {
            sentMessages.add(invocation.getArgument(0));
            return null;
        }).when(mailSender).send(any(MimeMessage.class));
    }

    @AfterEach
    void removeUploadedTestFiles() throws IOException {

        Path root = Paths.get("target/test-uploads");

        if (!Files.exists(root)) {
            return;
        }

        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best effort cleanup
                }
            });
        }
    }

    protected String uniqueEmail(String prefix) {
        return prefix + "." + UUID.randomUUID() + "@example.com";
    }

    protected long insertUser(
            String email,
            String rawPassword,
            String role,
            boolean active,
            boolean verified
    ) {
        return jdbc.queryForObject(
                """
                INSERT INTO public.users
                    (first_name, last_name, email, password_hash,
                     role, age, is_active, email_verified)
                VALUES ('Test', 'User', ?, ?, ?::user_role, 30, ?, ?)
                RETURNING user_id
                """,
                Long.class,
                email,
                passwordEncoder.encode(rawPassword),
                role,
                active,
                verified
        );
    }

    protected long insertProvider(
            long userId,
            String approvalStatus,
            boolean active
    ) {
        return jdbc.queryForObject(
                """
                INSERT INTO public.providers
                    (user_id, provider_name, provider_type, city,
                     neighborhood, address, contact_phone,
                     is_active, approval_status)
                VALUES (?, 'Test Salon', 'HAIR_SALON'::provider_type,
                        'Tehran', 'Valiasr', 'Test address',
                        '09120000000', ?, ?::provider_approval_status)
                RETURNING provider_id
                """,
                Long.class,
                userId,
                active,
                approvalStatus
        );
    }

    protected TestProvider createProvider(
            String approvalStatus,
            boolean providerActive,
            boolean userActive
    ) {
        String email = uniqueEmail("provider");
        long userId = insertUser(
                email,
                PASSWORD,
                "PROVIDER",
                userActive,
                true
        );
        long providerId = insertProvider(
                userId,
                approvalStatus,
                providerActive
        );

        return new TestProvider(userId, providerId, email, PASSWORD);
    }

    protected TestProvider createProvider(String approvalStatus) {
        return createProvider(approvalStatus, true, true);
    }

    protected long createCustomer() {
        return insertUser(
                uniqueEmail("customer"),
                PASSWORD,
                "CUSTOMER",
                true,
                true
        );
    }

    protected TestAccount createCustomerAccount() {
        String email = uniqueEmail("customer");
        long userId = insertUser(
                email,
                PASSWORD,
                "CUSTOMER",
                true,
                true
        );
        return new TestAccount(userId, email, PASSWORD);
    }

    protected TestAccount createAdminAccount() {
        String email = uniqueEmail("admin");
        long userId = insertUser(
                email,
                PASSWORD,
                "ADMIN",
                true,
                true
        );
        return new TestAccount(userId, email, PASSWORD);
    }

    // Provider user without a provider profile (for profile-creation tests).
    protected TestAccount createProviderUser() {
        String email = uniqueEmail("provider");
        long userId = insertUser(
                email,
                PASSWORD,
                "PROVIDER",
                true,
                true
        );
        return new TestAccount(userId, email, PASSWORD);
    }

    protected long insertService(
            long providerId,
            String name,
            long price,
            int durationMinutes,
            boolean active
    ) {
        return jdbc.queryForObject(
                """
                INSERT INTO public.services
                    (provider_id, service_name, price, duration_minutes,
                     category_id, is_active)
                VALUES (?, ?, ?, ?, 'hair', ?)
                RETURNING service_id
                """,
                Long.class,
                providerId,
                name,
                price,
                durationMinutes,
                active
        );
    }

    protected String login(String email, String password) throws Exception {

        String body = objectMapper.writeValueAsString(
                Map.of("email", email, "password", password)
        );

        MvcResult result = mockMvc.perform(
                        post("/api/auth/login")
                                .contentType(JSON)
                                .content(body)
                )
                .andExpect(status().isOk())
                .andReturn();

        return readJson(result).path("accessToken").asText();
    }

    protected String bearer(String token) {
        return "Bearer " + token;
    }

    protected String content(MvcResult result) throws Exception {
        return result.getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    protected JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(content(result));
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    protected String lastEmailedCode() throws Exception {

        assertFalse(sentMessages.isEmpty(), "No email was sent");

        MimeMessage message =
                sentMessages.get(sentMessages.size() - 1);

        String text = extractText(message);

        Matcher matcher = Pattern
                .compile("(?<!\\d)(\\d{6})(?!\\d)")
                .matcher(text);

        assertTrue(
                matcher.find(),
                "No six-digit code found in the email body"
        );

        return matcher.group(1);
    }

    private String extractText(Part part) throws Exception {

        Object content = part.getContent();

        if (content instanceof Multipart multipart) {

            StringBuilder builder = new StringBuilder();

            for (int i = 0; i < multipart.getCount(); i++) {
                builder.append(extractText(multipart.getBodyPart(i)));
            }

            return builder.toString();
        }

        return content == null ? "" : content.toString();
    }

    protected long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    protected boolean serviceIsActive(long serviceId) {
        Boolean value = jdbc.queryForObject(
                "SELECT is_active FROM public.services WHERE service_id = ?",
                Boolean.class,
                serviceId
        );
        return Boolean.TRUE.equals(value);
    }

    protected String serviceName(long serviceId) {
        return jdbc.queryForObject(
                "SELECT service_name FROM public.services WHERE service_id = ?",
                String.class,
                serviceId
        );
    }

    protected long insertGalleryImage(
            long providerId,
            String imageType,
            int displayOrder
    ) {
        return jdbc.queryForObject(
                """
                INSERT INTO public.provider_images
                    (provider_id, image_url, image_type, display_order)
                VALUES (?, ?, ?, ?)
                RETURNING image_id
                """,
                Long.class,
                providerId,
                "/api/public/provider-images/"
                        + UUID.randomUUID() + ".png",
                imageType,
                displayOrder
        );
    }

    protected String providerCover(long providerId) {
        return jdbc.queryForObject(
                "SELECT cover_image_url FROM public.providers "
                        + "WHERE provider_id = ?",
                String.class,
                providerId
        );
    }

    protected long countGallery(long providerId) {
        return count(
                "SELECT count(*) FROM public.provider_images "
                        + "WHERE provider_id = ?",
                providerId
        );
    }

    protected Path providerUploadDirectory() {
        return Paths.get("target/test-uploads/providers")
                .toAbsolutePath()
                .normalize();
    }

    protected Path profileUploadDirectory() {
        return Paths.get("target/test-uploads/profiles")
                .toAbsolutePath()
                .normalize();
    }

    protected String filenameOf(String imageUrl) {
        int slash = imageUrl.lastIndexOf('/');
        return imageUrl.substring(slash + 1);
    }

    protected Path uploadedProviderFile(String imageUrl) {
        return providerUploadDirectory().resolve(filenameOf(imageUrl));
    }

    protected Path uploadedProfileFile(String imageUrl) {
        return profileUploadDirectory().resolve(filenameOf(imageUrl));
    }

    protected long insertWorkingHours(
            long providerId,
            String dayOfWeek,
            String startTime,
            String endTime
    ) {
        return jdbc.queryForObject(
                """
                INSERT INTO public.working_hours
                    (provider_id, day_of_week, start_time, end_time)
                VALUES (?, CAST(? AS week_day),
                        CAST(? AS time), CAST(? AS time))
                RETURNING working_hours_id
                """,
                Long.class,
                providerId,
                dayOfWeek,
                startTime,
                endTime
        );
    }

    protected long insertAppointment(
            long customerId,
            long providerId,
            java.time.OffsetDateTime startAt,
            java.time.OffsetDateTime endAt,
            String status,
            long totalPrice,
            int durationMinutes
    ) {
        return jdbc.queryForObject(
                """
                INSERT INTO public.appointments
                    (customer_id, provider_id, start_at, end_at, status,
                     total_price, total_duration_minutes,
                     created_at, updated_at)
                VALUES (?, ?, ?, ?, CAST(? AS appointment_status),
                        ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                RETURNING appointment_id
                """,
                Long.class,
                customerId,
                providerId,
                startAt,
                endAt,
                status,
                totalPrice,
                durationMinutes
        );
    }

    protected long insertAppointmentItem(
            long appointmentId,
            long providerId,
            Long serviceId,
            String serviceName,
            String categoryName,
            long price,
            int durationMinutes,
            int itemOrder
    ) {
        return jdbc.queryForObject(
                """
                INSERT INTO public.appointment_items
                    (appointment_id, provider_id, service_id,
                     service_name_snapshot, category_snapshot,
                     price_snapshot, duration_snapshot_minutes, item_order)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING appointment_item_id
                """,
                Long.class,
                appointmentId,
                providerId,
                serviceId,
                serviceName,
                categoryName,
                price,
                durationMinutes,
                itemOrder
        );
    }

    protected java.time.LocalDate tomorrow() {
        return java.time.LocalDate.now(
                java.time.ZoneId.of("Asia/Tehran")
        ).plusDays(1);
    }

    protected long cityId(String name) {
        return jdbc.queryForObject(
                "SELECT city_id FROM public.cities WHERE name = ? LIMIT 1",
                Long.class,
                name
        );
    }

    public record TestProvider(
            long userId,
            long providerId,
            String email,
            String password
    ) {
    }

    public record TestAccount(
            long userId,
            String email,
            String password
    ) {
    }
}

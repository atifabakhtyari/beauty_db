
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import com.beautybooking.beauty_booking.support.TestImages;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProfileImageIntegrationTest extends IntegrationTestSupport {

    private static final String PROFILE_IMAGE = "/api/me/profile-image";

    @Test
    void uploadStoresFileAndUpdatesUser() throws Exception {

        TestAccount user = createCustomerAccount();
        String token = login(user.email(), user.password());

        MvcResult result = upload(token, png())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").value(startsWith(
                        "/api/public/profile-images/")))
                .andReturn();

        String url = readJson(result).path("profileImageUrl").asText();

        flushAndClear();

        assertEquals(url, jdbc.queryForObject(
                "SELECT profile_image_url FROM public.users "
                        + "WHERE user_id = ?",
                String.class,
                user.userId()
        ));
        assertTrue(Files.isRegularFile(uploadedProfileFile(url)));

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Content-Type", startsWith("image/png")));
    }

    @Test
    void replacingProfileImageDeletesPreviousFile() throws Exception {

        TestAccount user = createCustomerAccount();
        String token = login(user.email(), user.password());

        String first = readJson(upload(token, png())
                .andExpect(status().isOk())
                .andReturn()).path("profileImageUrl").asText();

        String second = readJson(upload(token, jpeg())
                .andExpect(status().isOk())
                .andReturn()).path("profileImageUrl").asText();

        assertNotEquals(first, second);
        assertFalse(Files.exists(uploadedProfileFile(first)));
        assertTrue(Files.exists(uploadedProfileFile(second)));
    }

    @Test
    void nonImageUploadIsRejected() throws Exception {

        TestAccount user = createCustomerAccount();
        String token = login(user.email(), user.password());

        upload(token, textFile())
                .andExpect(status().isBadRequest());
    }

    @Test
    void deleteRemovesFileAndUrl() throws Exception {

        TestAccount user = createCustomerAccount();
        String token = login(user.email(), user.password());

        String url = readJson(upload(token, png())
                .andExpect(status().isOk())
                .andReturn()).path("profileImageUrl").asText();

        mockMvc.perform(delete(PROFILE_IMAGE)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileImageUrl").isEmpty());

        flushAndClear();

        assertFalse(Files.exists(uploadedProfileFile(url)));

        mockMvc.perform(delete(PROFILE_IMAGE)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
    }

    @Test
    void unauthenticatedUploadIsRejected() throws Exception {

        mockMvc.perform(multipart(PROFILE_IMAGE).file(png()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidPublicFilenameIsRejected() throws Exception {

        mockMvc.perform(get(
                        "/api/public/profile-images/not-a-uuid.png"))
                .andExpect(status().isBadRequest());
    }

    // ---------- helpers ----------

    private ResultActions upload(
            String token,
            MockMultipartFile file
    ) throws Exception {
        return mockMvc.perform(
                multipart(PROFILE_IMAGE)
                        .file(file)
                        .header("Authorization", bearer(token))
        );
    }

    private MockMultipartFile png() {
        return new MockMultipartFile(
                "file", "avatar.png", "image/png", TestImages.png()
        );
    }

    private MockMultipartFile jpeg() {
        return new MockMultipartFile(
                "file", "avatar.jpg", "image/jpeg", TestImages.jpeg()
        );
    }

    private MockMultipartFile textFile() {
        return new MockMultipartFile(
                "file",
                "avatar.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "not an image".getBytes(StandardCharsets.UTF_8)
        );
    }
}

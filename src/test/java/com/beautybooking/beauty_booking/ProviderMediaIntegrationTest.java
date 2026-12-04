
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

class ProviderMediaIntegrationTest extends IntegrationTestSupport {

    private static final String COVER = "/api/provider/profile/cover-image";
    private static final String GALLERY = "/api/provider/profile/images";
    private static final String SERVICE_IMAGES =
            "/api/v1/provider/service-images";

    // ---------- cover image ----------

    @Test
    void uploadCoverStoresFileAndUpdatesProvider() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        MvcResult result = uploadCover(token, png())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverImageUrl").value(startsWith(
                        "/api/public/provider-images/")))
                .andReturn();

        String url = readJson(result).path("coverImageUrl").asText();

        flushAndClear();

        assertEquals(url, providerCover(provider.providerId()));
        assertTrue(Files.isRegularFile(uploadedProviderFile(url)));
    }

    @Test
    void uploadingNewCoverDeletesPreviousFile() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        String firstUrl = readJson(uploadCover(token, png())
                .andExpect(status().isOk())
                .andReturn()).path("coverImageUrl").asText();

        String secondUrl = readJson(uploadCover(token, jpeg())
                .andExpect(status().isOk())
                .andReturn()).path("coverImageUrl").asText();

        assertNotEquals(firstUrl, secondUrl);
        assertFalse(Files.exists(uploadedProviderFile(firstUrl)));
        assertTrue(Files.exists(uploadedProviderFile(secondUrl)));
    }

    @Test
    void nonImageCoverIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        uploadCover(token, textFile())
                .andExpect(status().isBadRequest());
    }

    @Test
    void corruptedPngIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        MockMultipartFile corrupted = new MockMultipartFile(
                "file",
                "broken.png",
                "image/png",
                TestImages.corruptedPng()
        );

        uploadCover(token, corrupted)
                .andExpect(status().isBadRequest());
    }

    @Test
    void oversizedCoverIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        MockMultipartFile oversized = new MockMultipartFile(
                "file",
                "large.png",
                "image/png",
                TestImages.oversizedPng()
        );

        // Depending on whether the servlet multipart limit or the service
        // size check triggers first, this is either 413 or 400.
        uploadCover(token, oversized)
                .andExpect(status().is4xxClientError());
    }

    @Test
    void deleteCoverRemovesFileAndUrl() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        String url = readJson(uploadCover(token, png())
                .andExpect(status().isOk())
                .andReturn()).path("coverImageUrl").asText();

        mockMvc.perform(delete(COVER)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        flushAndClear();

        assertEquals(null, providerCover(provider.providerId()));
        assertFalse(Files.exists(uploadedProviderFile(url)));

        mockMvc.perform(delete(COVER)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
    }

    // ---------- gallery ----------

    @Test
    void galleryUploadSetsCreatedAtAndOrder() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        uploadGallery(token, png(), "SALON")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageType").value("SALON"))
                .andExpect(jsonPath("$.displayOrder").value(0))
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.imageUrl").value(startsWith(
                        "/api/public/provider-images/")));

        uploadGallery(token, jpeg(), "PORTFOLIO")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageType").value("PORTFOLIO"))
                .andExpect(jsonPath("$.displayOrder").value(1));

        flushAndClear();

        assertEquals(2, countGallery(provider.providerId()));
    }

    @Test
    void invalidGalleryTypeIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        uploadGallery(token, png(), "OTHER")
                .andExpect(status().isBadRequest());
    }

    @Test
    void galleryIsLimitedToThirtyImages() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        for (int i = 0; i < 30; i++) {
            insertGalleryImage(provider.providerId(), "SALON", i);
        }

        uploadGallery(token, png(), "SALON")
                .andExpect(status().isBadRequest());
    }

    @Test
    void deleteGalleryImageRemovesRowAndFile() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        MvcResult uploaded = uploadGallery(token, png(), "SALON")
                .andExpect(status().isOk())
                .andReturn();

        long imageId = readJson(uploaded).path("imageId").asLong();
        String url = readJson(uploaded).path("imageUrl").asText();

        mockMvc.perform(delete(GALLERY + "/" + imageId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        flushAndClear();

        assertEquals(0, countGallery(provider.providerId()));
        assertFalse(Files.exists(uploadedProviderFile(url)));
    }

    @Test
    void deletingAnotherProvidersImageIsRejected() throws Exception {

        TestProvider owner = createProvider("APPROVED");
        TestProvider other = createProvider("APPROVED");

        long imageId = insertGalleryImage(
                owner.providerId(), "SALON", 0
        );

        mockMvc.perform(delete(GALLERY + "/" + imageId)
                        .header("Authorization",
                                bearer(login(other.email(),
                                        other.password()))))
                .andExpect(status().isNotFound());
    }

    // ---------- public profile and gallery ----------

    @Test
    void publicGalleryIsOnlyAvailableForApprovedProviders() throws Exception {

        TestProvider approved = createProvider("APPROVED");
        insertGalleryImage(approved.providerId(), "SALON", 0);

        mockMvc.perform(get("/api/public/providers/"
                        + approved.providerId() + "/images"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        TestProvider pending = createProvider("PENDING");
        insertGalleryImage(pending.providerId(), "SALON", 0);

        mockMvc.perform(get("/api/public/providers/"
                        + pending.providerId() + "/images"))
                .andExpect(status().isNotFound());
    }

    @Test
    void publicProfileIsOnlyAvailableForApprovedProviders()
            throws Exception {

        TestProvider approved = createProvider("APPROVED");

        mockMvc.perform(get("/api/public/providers/"
                        + approved.providerId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.providerName")
                        .value("Test Salon"))
                .andExpect(jsonPath("$.images").isArray());

        TestProvider pending = createProvider("PENDING");

        mockMvc.perform(get("/api/public/providers/"
                        + pending.providerId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void publicImageIsServedWithNoSniffHeader() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        String url = readJson(uploadCover(token, png())
                .andExpect(status().isOk())
                .andReturn()).path("coverImageUrl").asText();

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(
                        "Content-Type", startsWith("image/png")));
    }

    @Test
    void invalidPublicImageFilenameIsRejected() throws Exception {

        mockMvc.perform(get(
                        "/api/public/provider-images/not-a-uuid.png"))
                .andExpect(status().isBadRequest());
    }

    // ---------- service portfolio images ----------

    @Test
    void serviceImageUploadCreatesPortfolioItem() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Haircut", 100_000, 30, true
        );

        MvcResult result = uploadServiceImage(
                token, serviceId, png(), "sample work"
        )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.serviceId")
                        .value((int) serviceId))
                .andExpect(jsonPath("$.description")
                        .value("sample work"))
                .andExpect(jsonPath("$.createdAt").isString())
                .andReturn();

        String url = readJson(result).path("imageUrl").asText();

        flushAndClear();

        assertEquals(1, count(
                "SELECT count(*) FROM public.service_portfolio_items "
                        + "WHERE service_id = ?",
                serviceId
        ));
        assertTrue(Files.isRegularFile(uploadedProviderFile(url)));
    }

    @Test
    void serviceImageForAnotherProvidersServiceIsRejected()
            throws Exception {

        TestProvider owner = createProvider("APPROVED");
        TestProvider other = createProvider("APPROVED");

        long serviceId = insertService(
                owner.providerId(), "Haircut", 100_000, 30, true
        );

        uploadServiceImage(
                login(other.email(), other.password()),
                serviceId,
                png(),
                "not mine"
        ).andExpect(status().isNotFound());
    }

    @Test
    void serviceImageDescriptionIsLimited() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Haircut", 100_000, 30, true
        );

        uploadServiceImage(
                token,
                serviceId,
                png(),
                "x".repeat(1001)
        ).andExpect(status().isBadRequest());
    }

    @Test
    void missingServiceIdIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(multipart(SERVICE_IMAGES)
                        .file(png())
                        .header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
    }

    // ---------- authorization ----------

    @Test
    void customerCannotManageProviderImages() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        uploadCover(token, png())
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedCannotManageProviderImages() throws Exception {

        uploadCover(null, png())
                .andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private ResultActions uploadCover(
            String token,
            MockMultipartFile file
    ) throws Exception {

        var request = multipart(COVER).file(file);

        if (token != null) {
            request.header("Authorization", bearer(token));
        }

        return mockMvc.perform(request);
    }

    private ResultActions uploadGallery(
            String token,
            MockMultipartFile file,
            String imageType
    ) throws Exception {
        return mockMvc.perform(
                multipart(GALLERY)
                        .file(file)
                        .param("imageType", imageType)
                        .header("Authorization", bearer(token))
        );
    }

    private ResultActions uploadServiceImage(
            String token,
            long serviceId,
            MockMultipartFile file,
            String description
    ) throws Exception {
        return mockMvc.perform(
                multipart(SERVICE_IMAGES)
                        .file(file)
                        .param("serviceId", String.valueOf(serviceId))
                        .param("description", description)
                        .header("Authorization", bearer(token))
        );
    }

    private MockMultipartFile png() {
        return new MockMultipartFile(
                "file", "image.png", "image/png", TestImages.png()
        );
    }

    private MockMultipartFile jpeg() {
        return new MockMultipartFile(
                "file", "image.jpg", "image/jpeg", TestImages.jpeg()
        );
    }

    private MockMultipartFile textFile() {
        return new MockMultipartFile(
                "file",
                "note.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "not an image".getBytes(StandardCharsets.UTF_8)
        );
    }
}

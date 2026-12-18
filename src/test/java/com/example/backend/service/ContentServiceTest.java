package com.example.backend.service;

import com.example.backend.dto.AnnouncementRequest;
import com.example.backend.dto.AnnouncementResponse;
import com.example.backend.dto.CmsContentRequest;
import com.example.backend.dto.CmsContentResponse;
import com.example.backend.entity.Announcement;
import com.example.backend.entity.CmsContent;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.AnnouncementRepository;
import com.example.backend.repository.CmsContentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ContentServiceTest {

    @Mock
    private CmsContentRepository cmsContentRepository;

    @Mock
    private AnnouncementRepository announcementRepository;

    @InjectMocks
    private ContentService contentService;

    private Map<String, String> multilingual(String en, String fa, String ps) {
        return Map.of("en", en, "fa", fa, "ps", ps);
    }

    private Announcement createAnnouncement(boolean published, String language) {
        Announcement announcement = new Announcement();
        announcement.setTitle(multilingual("Title", "?????", "?????"));
        announcement.setBody(multilingual("Body", "???", "???"));
        announcement.setPublished(published);
        announcement.setLanguage(language);
        return announcement;
    }

    private AnnouncementRequest validAnnouncementRequest() {
        return new AnnouncementRequest(
                multilingual("New title", "????? ????", "??? ?????"),
                multilingual("New body", "??? ????", "??? ???"),
                true,
                "all"
        );
    }

    private void assertApiException(
            ApiException exception,
            HttpStatus expectedStatus,
            String expectedCode
    ) {
        assertEquals(expectedStatus, exception.getStatus());
        assertEquals(expectedCode, exception.getCode());
    }

    // -------------------------------------------------
    // CMS CONTENT TESTS
    // -------------------------------------------------

    @Test
    void listContentReturnsMappedContent() {
        CmsContent first = new CmsContent(
                "about", "header", "title",
                multilingual("About", "??????", "?? ???")
        );

        CmsContent second = new CmsContent(
                "home", "footer", "description",
                multilingual("Welcome", "??? ?????", "?? ???????")
        );

        when(cmsContentRepository.findAllByOrderByPageAscSectionAscContentKeyAsc())
                .thenReturn(List.of(first, second));

        List<CmsContentResponse> result = contentService.listContent();

        assertEquals(2, result.size());
        assertEquals("about", result.get(0).page());
        assertEquals("header", result.get(0).section());
        assertEquals("title", result.get(0).key());
        assertEquals("About", result.get(0).value().get("en"));

        assertEquals("home", result.get(1).page());
        assertEquals("description", result.get(1).key());

        verify(cmsContentRepository)
                .findAllByOrderByPageAscSectionAscContentKeyAsc();
    }

    @Test
    void listContentReturnsEmptyListWhenNoContentExists() {
        when(cmsContentRepository.findAllByOrderByPageAscSectionAscContentKeyAsc())
                .thenReturn(List.of());

        List<CmsContentResponse> result = contentService.listContent();

        assertTrue(result.isEmpty());
    }

    @Test
    void updateContentChangesValue() {
        CmsContent content = new CmsContent(
                "about", "header", "title",
                multilingual("Old", "?????", "???")
        );

        Map<String, String> newValue =
                multilingual("New", "????", "???");

        when(cmsContentRepository.findById(1L))
                .thenReturn(Optional.of(content));

        CmsContentResponse result = contentService.updateContent(
                1L, new CmsContentRequest(newValue)
        );

        assertEquals("New", result.value().get("en"));
        assertEquals("????", result.value().get("fa"));
        assertEquals("???", result.value().get("ps"));
        assertEquals("about", result.page());
        assertEquals("header", result.section());
        assertEquals("title", result.key());

        assertSame(newValue, content.getValue());

        verify(cmsContentRepository).findById(1L);
        verify(cmsContentRepository, never()).save(any());
    }

    @Test
    void updateContentThrowsNotFoundWhenContentDoesNotExist() {
        when(cmsContentRepository.findById(99L))
                .thenReturn(Optional.empty());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.updateContent(
                        99L,
                        new CmsContentRequest(multilingual("A", "?", "?"))
                )
        );

        assertApiException(exception, HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertEquals("Content not found", exception.getMessage());
    }

    // -------------------------------------------------
    // ANNOUNCEMENT RETRIEVAL TESTS
    // -------------------------------------------------

    @Test
    void listPublishedReturnsOnlyRepositoryPublishedAnnouncements() {
        Announcement announcement = createAnnouncement(true, "all");

        when(announcementRepository.findByPublishedTrueOrderByCreatedAtDesc())
                .thenReturn(List.of(announcement));

        List<AnnouncementResponse> result = contentService.listPublished();

        assertEquals(1, result.size());
        assertEquals("Title", result.get(0).title().get("en"));
        assertEquals("Body", result.get(0).body().get("en"));
        assertTrue(result.get(0).published());
        assertEquals("all", result.get(0).language());

        verify(announcementRepository)
                .findByPublishedTrueOrderByCreatedAtDesc();
    }

    @Test
    void listPublishedReturnsEmptyListWhenNoPublishedAnnouncementsExist() {
        when(announcementRepository.findByPublishedTrueOrderByCreatedAtDesc())
                .thenReturn(List.of());

        List<AnnouncementResponse> result = contentService.listPublished();

        assertTrue(result.isEmpty());
    }

    @Test
    void listAllReturnsPublishedAndUnpublishedAnnouncements() {
        Announcement published = createAnnouncement(true, "en");
        Announcement unpublished = createAnnouncement(false, "fa");

        when(announcementRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of(published, unpublished));

        List<AnnouncementResponse> result = contentService.listAll();

        assertEquals(2, result.size());
        assertTrue(result.get(0).published());
        assertFalse(result.get(1).published());
        assertEquals("en", result.get(0).language());
        assertEquals("fa", result.get(1).language());

        verify(announcementRepository).findAllByOrderByCreatedAtDesc();
    }

    @Test
    void listAllReturnsEmptyListWhenNoAnnouncementsExist() {
        when(announcementRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of());

        List<AnnouncementResponse> result = contentService.listAll();

        assertTrue(result.isEmpty());
    }

    // -------------------------------------------------
    // ANNOUNCEMENT CREATION TESTS
    // -------------------------------------------------

    @Test
    void createAnnouncementSavesAnnouncementWithProvidedValues() {
        AnnouncementRequest request = validAnnouncementRequest();

        when(announcementRepository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AnnouncementResponse result =
                contentService.createAnnouncement(request);

        ArgumentCaptor<Announcement> captor =
                ArgumentCaptor.forClass(Announcement.class);

        verify(announcementRepository).save(captor.capture());

        Announcement saved = captor.getValue();

        assertEquals("New title", saved.getTitle().get("en"));
        assertEquals("New body", saved.getBody().get("en"));
        assertTrue(saved.getPublished());
        assertEquals("all", saved.getLanguage());

        assertEquals("New title", result.title().get("en"));
        assertEquals("New body", result.body().get("en"));
        assertTrue(result.published());
    }

    @Test
    void createAnnouncementDefaultsPublishedToTrue() {
        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("Title", "?????", "?????"),
                multilingual("Body", "???", "???"),
                null,
                "en"
        );

        when(announcementRepository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AnnouncementResponse result =
                contentService.createAnnouncement(request);

        assertTrue(result.published());
    }

    @Test
    void createAnnouncementDefaultsLanguageToAll() {
        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("Title", "?????", "?????"),
                multilingual("Body", "???", "???"),
                true,
                null
        );

        when(announcementRepository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AnnouncementResponse result =
                contentService.createAnnouncement(request);

        assertEquals("all", result.language());
    }

    @Test
    void createAnnouncementSupportsEnglishLanguage() {
        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("Title", "?????", "?????"),
                multilingual("Body", "???", "???"),
                true,
                "en"
        );

        when(announcementRepository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AnnouncementResponse result =
                contentService.createAnnouncement(request);

        assertEquals("en", result.language());
    }

    @Test
    void createAnnouncementSupportsDariLanguage() {
        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("Title", "?????", "?????"),
                multilingual("Body", "???", "???"),
                true,
                "fa"
        );

        when(announcementRepository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AnnouncementResponse result =
                contentService.createAnnouncement(request);

        assertEquals("fa", result.language());
    }

    @Test
    void createAnnouncementSupportsPashtoLanguage() {
        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("Title", "?????", "?????"),
                multilingual("Body", "???", "???"),
                true,
                "ps"
        );

        when(announcementRepository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AnnouncementResponse result =
                contentService.createAnnouncement(request);

        assertEquals("ps", result.language());
    }

    @Test
    void createAnnouncementRejectsNullTitle() {
        AnnouncementRequest request = new AnnouncementRequest(
                null,
                multilingual("Body", "???", "???"),
                true,
                "all"
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.createAnnouncement(request)
        );

        assertApiException(exception, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        assertEquals("An English title is required", exception.getMessage());

        verify(announcementRepository, never()).save(any());
    }

    @Test
    void createAnnouncementRejectsMissingEnglishTitle() {
        AnnouncementRequest request = new AnnouncementRequest(
                Map.of("fa", "?????", "ps", "?????"),
                multilingual("Body", "???", "???"),
                true,
                "all"
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.createAnnouncement(request)
        );

        assertApiException(exception, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        verify(announcementRepository, never()).save(any());
    }

    @Test
    void createAnnouncementRejectsBlankEnglishTitle() {
        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("   ", "?????", "?????"),
                multilingual("Body", "???", "???"),
                true,
                "all"
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.createAnnouncement(request)
        );

        assertApiException(exception, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        verify(announcementRepository, never()).save(any());
    }

    @Test
    void createAnnouncementRejectsInvalidLanguage() {
        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("Title", "?????", "?????"),
                multilingual("Body", "???", "???"),
                true,
                "de"
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.createAnnouncement(request)
        );

        assertApiException(exception, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        assertEquals("Invalid language", exception.getMessage());

        verify(announcementRepository, never()).save(any());
    }

    // -------------------------------------------------
    // ANNOUNCEMENT UPDATE TESTS
    // -------------------------------------------------

    @Test
    void updateAnnouncementChangesExistingAnnouncement() {
        Announcement existing = createAnnouncement(false, "en");

        when(announcementRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        AnnouncementResponse result =
                contentService.updateAnnouncement(1L, validAnnouncementRequest());

        assertEquals("New title", existing.getTitle().get("en"));
        assertEquals("New body", existing.getBody().get("en"));
        assertTrue(existing.getPublished());
        assertEquals("all", existing.getLanguage());

        assertEquals("New title", result.title().get("en"));
        assertEquals("New body", result.body().get("en"));
        assertTrue(result.published());

        verify(announcementRepository).findById(1L);
        verify(announcementRepository, never()).save(any());
    }

    @Test
    void updateAnnouncementThrowsNotFoundWhenAnnouncementDoesNotExist() {
        when(announcementRepository.findById(99L))
                .thenReturn(Optional.empty());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.updateAnnouncement(
                        99L, validAnnouncementRequest()
                )
        );

        assertApiException(exception, HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertEquals("Announcement not found", exception.getMessage());
    }

    @Test
    void updateAnnouncementRejectsInvalidLanguage() {
        Announcement existing = createAnnouncement(true, "all");

        when(announcementRepository.findById(1L))
                .thenReturn(Optional.of(existing));

        AnnouncementRequest request = new AnnouncementRequest(
                multilingual("Title", "?????", "?????"),
                multilingual("Body", "???", "???"),
                true,
                "invalid"
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.updateAnnouncement(1L, request)
        );

        assertApiException(exception, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        verify(announcementRepository, never()).save(any());
    }

    // -------------------------------------------------
    // ANNOUNCEMENT DELETION TESTS
    // -------------------------------------------------

    @Test
    void deleteAnnouncementDeletesExistingAnnouncement() {
        when(announcementRepository.existsById(1L)).thenReturn(true);

        assertDoesNotThrow(() -> contentService.deleteAnnouncement(1L));

        verify(announcementRepository).existsById(1L);
        verify(announcementRepository).deleteById(1L);
    }

    @Test
    void deleteAnnouncementThrowsNotFoundWhenAnnouncementDoesNotExist() {
        when(announcementRepository.existsById(99L)).thenReturn(false);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> contentService.deleteAnnouncement(99L)
        );

        assertApiException(exception, HttpStatus.NOT_FOUND, "NOT_FOUND");
        assertEquals("Announcement not found", exception.getMessage());

        verify(announcementRepository, never()).deleteById(any());
    }
}


package com.example.backend;

import com.example.backend.dto.SiteSettingsDto;
import com.example.backend.entity.SiteSettings;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.SiteSettingsRepository;
import com.example.backend.service.SettingsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SettingsServiceTest {

    @Mock
    private SiteSettingsRepository siteSettingsRepository;

    @InjectMocks
    private SettingsService settingsService;

    @Test
    void getShouldReturnExistingSettings() {
        SiteSettings settings = new SiteSettings();

        when(siteSettingsRepository.findById(SiteSettings.SINGLETON_ID))
                .thenReturn(Optional.of(settings));

        SiteSettingsDto result = settingsService.get();

        assertEquals("R-Buffer", result.siteName());
        assertEquals("support@rbuffer.io", result.contactEmail());
        assertEquals("en", result.defaultLanguage());
        assertEquals(List.of("en", "fa", "ps"), result.supportedLanguages());

        verify(siteSettingsRepository, never()).save(any());
    }

    @Test
    void getShouldCreateDefaultSettingsWhenMissing() {
        when(siteSettingsRepository.findById(SiteSettings.SINGLETON_ID))
                .thenReturn(Optional.empty());

        when(siteSettingsRepository.save(any(SiteSettings.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SiteSettingsDto result = settingsService.get();

        assertEquals("R-Buffer", result.siteName());
        assertEquals("light", result.theme());

        verify(siteSettingsRepository).save(any(SiteSettings.class));
    }

    @Test
    void updateShouldSaveAllSettingsCorrectly() {
        SiteSettings settings = new SiteSettings();

        when(siteSettingsRepository.findById(SiteSettings.SINGLETON_ID))
                .thenReturn(Optional.of(settings));

        SiteSettingsDto request = new SiteSettingsDto(
                " My R-Buffer ",
                " admin@example.com ",
                "+93 700 123 456",
                "fa",
                List.of("en", "fa"),
                "dark",
                false
        );

        SiteSettingsDto result = settingsService.update(request);

        assertEquals("My R-Buffer", result.siteName());
        assertEquals("admin@example.com", result.contactEmail());
        assertEquals("fa", result.defaultLanguage());
        assertEquals(List.of("en", "fa"), result.supportedLanguages());
        assertEquals("dark", result.theme());
        assertFalse(result.enableNotifications());

        verify(siteSettingsRepository).findById(SiteSettings.SINGLETON_ID);
        verify(siteSettingsRepository, never()).save(any());
    }

    @Test
    void updateShouldRejectUnsupportedLanguage() {
        SiteSettingsDto request = new SiteSettingsDto(
                "R-Buffer",
                "admin@example.com",
                "+93 700 123 456",
                "en",
                List.of("en", "de"),
                "light",
                true
        );

        assertValidationError(request);
    }

    @Test
    void updateShouldRejectDuplicateLanguages() {
        SiteSettingsDto request = new SiteSettingsDto(
                "R-Buffer",
                "admin@example.com",
                "+93 700 123 456",
                "en",
                List.of("en", "en"),
                "light",
                true
        );

        assertValidationError(request);
    }

    @Test
    void updateShouldRejectDefaultLanguageNotInSupportedLanguages() {
        SiteSettingsDto request = new SiteSettingsDto(
                "R-Buffer",
                "admin@example.com",
                "+93 700 123 456",
                "fa",
                List.of("en", "ps"),
                "light",
                true
        );

        assertValidationError(request);
    }

    @Test
    void updateShouldRejectInvalidTheme() {
        SiteSettingsDto request = new SiteSettingsDto(
                "R-Buffer",
                "admin@example.com",
                "+93 700 123 456",
                "en",
                List.of("en"),
                "blue",
                true
        );

        assertValidationError(request);
    }

    @Test
    void updateShouldRejectEmptySupportedLanguages() {
        SiteSettingsDto request = new SiteSettingsDto(
                "R-Buffer",
                "admin@example.com",
                "+93 700 123 456",
                "en",
                List.of(),
                "light",
                true
        );

        assertValidationError(request);
    }

    @Test
    void updateShouldRejectNullRequest() {
        assertValidationError(null);
    }

    private void assertValidationError(SiteSettingsDto request) {
        ApiException exception = assertThrows(
                ApiException.class,
                () -> settingsService.update(request)
        );

        assertEquals("VALIDATION_ERROR", exception.getCode());
        assertEquals(400, exception.getStatus().value());

        verifyNoInteractions(siteSettingsRepository);
    }
}


package com.example.backend.service;

import com.example.backend.dto.SiteSettingsDto;
import com.example.backend.entity.SiteSettings;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.SiteSettingsRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class SettingsService {

    private static final Set<String> LANGUAGES = Set.of("en", "fa", "ps");
    private static final Set<String> THEMES = Set.of("light", "dark", "auto");

    private final SiteSettingsRepository siteSettingsRepository;

    public SettingsService(SiteSettingsRepository siteSettingsRepository) {
        this.siteSettingsRepository = siteSettingsRepository;
    }

    @Transactional(readOnly = true)
    public SiteSettingsDto get() {
        return SiteSettingsDto.from(current());
    }

    @Transactional
    public SiteSettingsDto update(SiteSettingsDto dto) {
        validate(dto);

        SiteSettings s = current();

        s.setSiteName(dto.siteName().trim());
        s.setContactEmail(dto.contactEmail().trim());
        s.setContactPhone(dto.contactPhone().trim());
        s.setDefaultLanguage(dto.defaultLanguage().trim());

        List<String> languages = dto.supportedLanguages().stream()
                .map(String::trim)
                .toList();

        s.setSupportedLanguages(String.join(",", languages));
        s.setTheme(dto.theme().trim());
        s.setEnableNotifications(dto.enableNotifications());

        return SiteSettingsDto.from(s);
    }

    private void validate(SiteSettingsDto dto) {
        if (dto == null) {
            throw validationError("Settings request is required");
        }

        if (dto.siteName() == null || dto.siteName().isBlank()
                || dto.contactEmail() == null || dto.contactEmail().isBlank()
                || dto.contactPhone() == null || dto.contactPhone().isBlank()
                || dto.defaultLanguage() == null || dto.defaultLanguage().isBlank()
                || dto.theme() == null || dto.theme().isBlank()) {
            throw validationError("Required settings fields cannot be empty");
        }

        String defaultLanguage = dto.defaultLanguage().trim();
        String theme = dto.theme().trim();

        if (!LANGUAGES.contains(defaultLanguage)) {
            throw validationError("Default language must be en, fa, or ps");
        }

        if (!THEMES.contains(theme)) {
            throw validationError("Theme must be light, dark, or auto");
        }

        List<String> languages = dto.supportedLanguages();

        if (languages == null || languages.isEmpty()) {
            throw validationError("At least one supported language is required");
        }

        if (languages.size() > LANGUAGES.size()) {
            throw validationError("At most three languages are supported");
        }

        Set<String> uniqueLanguages = new HashSet<>();

        for (String language : languages) {
            if (language == null || language.isBlank()) {
                throw validationError("Supported languages cannot contain empty values");
            }

            String normalized = language.trim();

            if (!LANGUAGES.contains(normalized)) {
                throw validationError("Supported languages must be en, fa, or ps");
            }

            if (!uniqueLanguages.add(normalized)) {
                throw validationError("Duplicate supported languages are not allowed");
            }
        }

        if (!uniqueLanguages.contains(defaultLanguage)) {
            throw validationError("Default language must be included in supported languages");
        }
    }

    // Creates the single settings row the first time it is needed
    private SiteSettings current() {
        return siteSettingsRepository.findById(SiteSettings.SINGLETON_ID)
                .orElseGet(() -> siteSettingsRepository.save(new SiteSettings()));
    }

    private ApiException validationError(String message) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                message
        );
    }
}

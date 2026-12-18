
package com.example.backend.dto;

import com.example.backend.entity.SiteSettings;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Arrays;
import java.util.List;

public record SiteSettingsDto(

        @NotBlank(message = "Site name is required")
        @Size(max = 100, message = "Site name cannot exceed 100 characters")
        String siteName,

        @NotBlank(message = "Contact email is required")
        @Email(message = "Contact email must be valid")
        @Size(max = 150, message = "Contact email cannot exceed 150 characters")
        String contactEmail,

        @NotBlank(message = "Contact phone is required")
        @Size(max = 30, message = "Contact phone cannot exceed 30 characters")
        @Pattern(
                regexp = "^[+0-9()\\-\\s]{6,30}$",
                message = "Contact phone contains invalid characters"
        )
        String contactPhone,

        @NotBlank(message = "Default language is required")
        @Pattern(
                regexp = "^(en|fa|ps)$",
                message = "Default language must be en, fa, or ps"
        )
        String defaultLanguage,

        @NotEmpty(message = "At least one supported language is required")
        @Size(max = 3, message = "At most three languages are supported")
        List<
                @Pattern(
                        regexp = "^(en|fa|ps)$",
                        message = "Supported languages must be en, fa, or ps"
                ) String
        > supportedLanguages,

        @NotBlank(message = "Theme is required")
        @Pattern(
                regexp = "^(light|dark|auto)$",
                message = "Theme must be light, dark, or auto"
        )
        String theme,

        boolean enableNotifications

) {

    public static SiteSettingsDto from(SiteSettings s) {
        return new SiteSettingsDto(
                s.getSiteName(),
                s.getContactEmail(),
                s.getContactPhone(),
                s.getDefaultLanguage(),
                Arrays.stream(s.getSupportedLanguages().split(","))
                        .map(String::trim)
                        .filter(x -> !x.isEmpty())
                        .toList(),
                s.getTheme(),
                Boolean.TRUE.equals(s.getEnableNotifications())
        );
    }
}

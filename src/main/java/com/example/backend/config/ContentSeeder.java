package com.example.backend.config;

import com.example.backend.entity.CmsContent;
import com.example.backend.entity.SiteSettings;
import com.example.backend.repository.CmsContentRepository;
import com.example.backend.repository.SiteSettingsRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Creates the starting website text and the default settings row on first start.
 * Rows that already exist are never overwritten, so anything an admin edits is kept.
 */
@Component
public class ContentSeeder implements ApplicationRunner {

    private final CmsContentRepository cmsContentRepository;
    private final SiteSettingsRepository siteSettingsRepository;

    public ContentSeeder(CmsContentRepository cmsContentRepository, SiteSettingsRepository siteSettingsRepository) {
        this.cmsContentRepository = cmsContentRepository;
        this.siteSettingsRepository = siteSettingsRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!siteSettingsRepository.existsById(SiteSettings.SINGLETON_ID)) {
            siteSettingsRepository.save(new SiteSettings());
        }

        add("home", "hero", "heroTitle", "Digital Products Made Simple", "محصولات دیجیتال به سادگی", "ډیجیټل محصولات په اسانۍ سره");
        add("home", "hero", "heroSubtitle", "A professional marketplace for digital products with secure multi-currency wallets and transparent payments.", "یک بازار حرفه‌ای برای محصولات دیجیتال با کیف‌پول‌های چندارزی امن و پرداخت‌های شفاف.", "د ډیجیټل محصولاتو لپاره مسلکي بازار، د څو اسعارو خوندي بټو او روڼو تادیاتو سره.");
        add("about", "mission", "missionText", "R-Buffer provides a trusted environment for purchasing digital products using secure wallets in supported currencies.", "R-Buffer محیطی قابل اعتماد برای خرید محصولات دیجیتال با استفاده از کیف‌پول‌های امن در ارزهای پشتیبانی‌شده فراهم می‌کند.", "R-Buffer د ملاتړ شوو اسعارو په خوندي بټو کې د ډیجیټل محصولاتو د پېرلو لپاره باوري چاپېریال برابروي.");
        add("contact", "info", "email", "support@rbuffer.io", "support@rbuffer.io", "support@rbuffer.io");
        add("footer", "about", "aboutText", "R-Buffer is a digital product marketplace with secure multi-currency wallets.", "R-Buffer بازار محصولات دیجیتال با کیف‌پول‌های چندارزی امن است.", "R-Buffer د خوندي څو اسعارو بټو سره د ډیجیټل محصولاتو بازار دی.");
    }

    private void add(String page, String section, String key, String en, String fa, String ps) {
        if (cmsContentRepository.findAllByOrderByPageAscSectionAscContentKeyAsc().stream()
                .anyMatch(c -> c.getPage().equals(page) && c.getSection().equals(section) && c.getContentKey().equals(key))) {
            return;
        }
        CmsContent content = new CmsContent(page, section, key, Map.of("en", en, "fa", fa, "ps", ps));
        cmsContentRepository.save(content);
    }
}

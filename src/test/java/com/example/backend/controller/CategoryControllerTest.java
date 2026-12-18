
package com.example.backend.controller;

import com.example.backend.dto.CategoryRequest;
import com.example.backend.entity.Category;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.CategoryRepository;
import com.example.backend.repository.UserRepository;
import com.example.backend.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties =
        "spring.datasource.url=jdbc:h2:mem:category_controller_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@Transactional
class CategoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private User createUser(Role role) {

        User user = new User();

        user.setFullName("Category Controller Test");
        user.setEmail("category-" + UUID.randomUUID() + "@example.com");
        user.setPhone("+93700123456");
        user.setPassword(passwordEncoder.encode("TestPassword123!"));
        user.setRole(role);
        user.setStatus(UserStatus.APPROVED);

        return userRepository.saveAndFlush(user);
    }

    private String tokenFor(User user) {

        return jwtService.generateToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    private Category createCategory(boolean active) {

        Category category = new Category();

        category.setName(Map.of(
                "en", "Test Category",
                "fa", "دسته آزمایشی",
                "ps", "ازمایښتي کټګوري"
        ));

        category.setDescription(Map.of(
                "en", "Test category description",
                "fa", "توضیحات دسته آزمایشی",
                "ps", "د ازمایښتي کټګورۍ تشریح"
        ));

        category.setIcon("laptop");
        category.setImage("category-test.jpg");
        category.setDisplayOrder(1);
        category.setActive(active);

        return categoryRepository.saveAndFlush(category);
    }

    private CategoryRequest validRequest() {

        return new CategoryRequest(
                Map.of(
                        "en", "New Category",
                        "fa", "دسته جدید",
                        "ps", "نوې کټګوري"
                ),
                Map.of(
                        "en", "New category description",
                        "fa", "توضیحات دسته جدید",
                        "ps", "د نوې کټګورۍ تشریح"
                ),
                "computer",
                "new-category.jpg",
                2,
                true
        );
    }

    private String json(CategoryRequest request) throws Exception {
        return objectMapper.writeValueAsString(request);
    }

    // PUBLIC CATEGORY ACCESS

    @Test
    void unauthenticatedUserShouldViewOnlyActiveCategories()
            throws Exception {

        Category active = createCategory(true);
        createCategory(false);

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id")
                        .value(active.getId().intValue()))
                .andExpect(jsonPath("$[0].active").value(true));
    }

    @Test
    void unauthenticatedUserShouldViewActiveCategoryDetails()
            throws Exception {

        Category category = createCategory(true);

        mockMvc.perform(get("/api/categories/" + category.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(category.getId().intValue()));
    }

    @Test
    void publicEndpointShouldHideInactiveCategoryDetails()
            throws Exception {

        Category category = createCategory(false);

        mockMvc.perform(get("/api/categories/" + category.getId()))
                .andExpect(status().isNotFound());
    }

    // ADMIN CATEGORY ACCESS

    @Test
    void adminShouldViewAllCategoriesIncludingInactive()
            throws Exception {

        User admin = createUser(Role.ADMIN);

        createCategory(true);
        createCategory(false);

        mockMvc.perform(get("/api/admin/categories")
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void adminShouldViewInactiveCategoryDetails()
            throws Exception {

        User admin = createUser(Role.ADMIN);
        Category category = createCategory(false);

        mockMvc.perform(get("/api/admin/categories/" + category.getId())
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void customerShouldNotViewAdminCategoryList()
            throws Exception {

        User customer = createUser(Role.USER);

        mockMvc.perform(get("/api/admin/categories")
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserShouldNotViewAdminCategoryList()
            throws Exception {

        mockMvc.perform(get("/api/admin/categories"))
                .andExpect(status().isUnauthorized());
    }

    // CATEGORY CREATION

    @Test
    void adminShouldCreateCategory()
            throws Exception {

        User admin = createUser(Role.ADMIN);

        mockMvc.perform(post("/api/admin/categories")
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validRequest())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name.en").value("New Category"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void customerShouldNotCreateCategory()
            throws Exception {

        User customer = createUser(Role.USER);

        mockMvc.perform(post("/api/admin/categories")
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validRequest())))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedUserShouldNotCreateCategory()
            throws Exception {

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validRequest())))
                .andExpect(status().isUnauthorized());
    }

    // CATEGORY UPDATE

    @Test
    void adminShouldUpdateCategory()
            throws Exception {

        User admin = createUser(Role.ADMIN);
        Category category = createCategory(true);

        mockMvc.perform(put("/api/admin/categories/" + category.getId())
                        .header("Authorization", "Bearer " + tokenFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validRequest())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name.en").value("New Category"));
    }

    @Test
    void customerShouldNotUpdateCategory()
            throws Exception {

        User customer = createUser(Role.USER);
        Category category = createCategory(true);

        mockMvc.perform(put("/api/admin/categories/" + category.getId())
                        .header("Authorization", "Bearer " + tokenFor(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(validRequest())))
                .andExpect(status().isForbidden());
    }

    // CATEGORY DEACTIVATION

    @Test
    void adminShouldDeactivateCategory()
            throws Exception {

        User admin = createUser(Role.ADMIN);
        Category category = createCategory(true);

        mockMvc.perform(delete("/api/admin/categories/" + category.getId())
                        .header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/categories/" + category.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void customerShouldNotDeactivateCategory()
            throws Exception {

        User customer = createUser(Role.USER);
        Category category = createCategory(true);

        mockMvc.perform(delete("/api/admin/categories/" + category.getId())
                        .header("Authorization", "Bearer " + tokenFor(customer)))
                .andExpect(status().isForbidden());
    }
}

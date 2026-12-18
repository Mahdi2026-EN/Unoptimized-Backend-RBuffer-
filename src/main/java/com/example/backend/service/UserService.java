
package com.example.backend.service;

import com.example.backend.dto.RegisterRequest;
import com.example.backend.dto.UpdateProfileRequest;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.UserRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    // =========================
    // REGISTER USER
    // =========================
    @Transactional
    public User registerUser(RegisterRequest request) {

        String email = normalizeEmail(request.getEmail());

        if (userRepository.existsByEmail(email)) {
            throw emailTaken();
        }

        User user = new User();
        user.setFullName(request.getFullName().trim());
        user.setEmail(email);
        user.setPhone(request.getPhone().trim());
        // Keep the legacy non-null database column empty; credentials are unused.
        user.setLegacyCredential("");

        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw emailTaken();
        }
    }

    // =========================
    // CURRENT USER
    // =========================
    @Transactional(readOnly = true)
    public User getByEmail(String email) {
        String normalizedEmail = normalizeEmail(email);

        return userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"));
    }

    // =========================
    // APPROVED CUSTOMER ACCESS
    // =========================
    @Transactional(readOnly = true)
    public User requireApprovedCustomer(String email) {

        User user = getByEmail(email);

        if (user.getRole() != Role.USER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Customer access only");
        }

        if (user.getStatus() != UserStatus.APPROVED) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ACCOUNT_NOT_APPROVED",
                    "Your account is not approved to access the customer shop");
        }

        return user;
    }

    // =========================
    // UPDATE PROFILE
    // =========================
    @Transactional
    public User updateProfile(String email, UpdateProfileRequest request) {

        String fullName = normalizeProfileValue(request.getFullName());
        String phone = normalizeProfileValue(request.getPhone());

        User user = getByEmail(email);
        user.setFullName(fullName);
        user.setPhone(phone);

        return userRepository.save(user);
    }

    private static String normalizeProfileValue(String value) {

        if (value == null || value.trim().isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PROFILE",
                    "Profile name and phone must not be empty");
        }

        return value.trim();
    }

    private static ApiException emailTaken() {
        return new ApiException(
                HttpStatus.CONFLICT,
                "EMAIL_TAKEN",
                "Email is already registered");
    }

}

package com.example.backend.controller;

import com.example.backend.dto.UpdateProfileRequest;
import com.example.backend.dto.UserResponse;
import com.example.backend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    // Look up a user by email.
    @GetMapping("/{email}")
    public ResponseEntity<UserResponse> getMyProfile(@PathVariable String email) {
        return ResponseEntity.ok(
                new UserResponse(userService.getByEmail(email)));
    }

    // Update a user's name and phone.
    @PatchMapping("/{email}")
    public ResponseEntity<UserResponse> updateMyProfile(
            @PathVariable String email,
            @Valid @RequestBody UpdateProfileRequest request) {

        return ResponseEntity.ok(new UserResponse(
                userService.updateProfile(email, request)));
    }
}

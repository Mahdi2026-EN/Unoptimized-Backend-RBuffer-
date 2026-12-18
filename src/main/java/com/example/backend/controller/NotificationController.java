package com.example.backend.controller;

import com.example.backend.dto.NotificationResponse;
import com.example.backend.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/mine")
    public List<NotificationResponse> mine(@RequestParam String email) {
        return notificationService.listMine(email);
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<Void> markRead(@RequestParam String email, @PathVariable Long id) {
        notificationService.markRead(email, id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/read-all")
    public ResponseEntity<Void> markAllRead(@RequestParam String email) {
        notificationService.markAllRead(email);
        return ResponseEntity.noContent().build();
    }
}

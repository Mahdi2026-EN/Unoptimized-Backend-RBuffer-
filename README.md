# R-Buffer Backend — Unoptimized Version

## About This Repository

This repository contains an earlier and unoptimized version of the **R-Buffer backend**, developed during the initial stages of the project.

It represents an important part of the project's development history. It contains the initial backend implementation and the foundations of several core platform features.

However, this version has architectural, security, and production-readiness limitations. It should not be considered the final or recommended backend for a real production environment.

A separate, optimized version of the R-Buffer backend was developed afterward to address weaknesses found during the review and development process.

## Main Features

This version includes implementations related to:

- User registration and account management
- Product and category management
- Customer and administrator operations
- Order management
- Payment requests
- Credit and wallet functionality
- Identity verification
- Notifications
- Website content and settings management

The exact implementation and security limitations of these features reflect the state of this earlier version.

## Known Weaknesses and Limitations

This repository is preserved as an earlier implementation, and it has several important limitations that should be considered.

### 1. Security and Authentication Limitations

- The source snapshot does not include the security configuration and authentication source files needed to verify a complete authentication and authorization implementation.
- The Maven configuration does not declare the Spring Security dependency.
- A complete, centralized security policy cannot be verified from the available source files.
- Protection against automated abuse, repeated login attempts, and request flooding is not demonstrated in this version.
- Access-control enforcement should not be assumed to be sufficient for a publicly exposed production system.

### 2. File and Upload Security

- Uploaded product images are exposed through a publicly accessible `/uploads/` resource mapping.
- The application uses local filesystem storage, which requires additional protection and deployment planning.
- The global multipart configuration allows files up to 10 MB and requests up to 12 MB; upload restrictions should be reviewed consistently across endpoints.
- Private identity-document storage requires additional protection and operational controls before production deployment.

### 3. Database and Deployment Limitations

- The default database configuration uses Hibernate's `ddl-auto=update`, which is not an ideal production database migration strategy.
- A reviewed and version-controlled database migration process is not established in the default configuration.
- Production deployment requires additional configuration for persistent storage, database backups, HTTPS, and environment-specific settings.

### 4. Configuration and Secret Management

- The application imports an optional `secrets.properties` file from the classpath.
- The uploaded build output contains a `target/classes/secrets.properties` file. Build artifacts should not be committed or distributed with real credentials or secrets.
- Sensitive configuration must be managed outside source control and generated build artifacts.

### 5. Production Readiness

This version requires further security review, deployment hardening, and operational safeguards before it can be considered suitable for a public production environment.

These limitations do not mean that every component is unusable. They identify areas that required improvement as the project evolved.

## The Optimized Backend

A separate and improved R-Buffer backend was developed to address the architectural, security, and production-readiness weaknesses identified during the development of this version.

The optimized backend represents a later stage of the project and should be treated as the separate, improved implementation.

**This repository is intentionally kept as the unoptimized version.** It is not intended to replace or represent the latest backend.

## Repository Purpose

This repository is maintained for:

- Preserving the earlier implementation.
- Documenting the project's development history.
- Understanding the original backend architecture.
- Comparing the earlier implementation with the optimized version.
- Demonstrating the improvements made during the project's development.

## Important Notice

**This is not the recommended backend for production deployment.**

For the improved implementation, refer to the separate optimized R-Buffer backend repository.

---

**Developed by Mahdi Jalali**

GitHub: https://github.com/Mahdi2026-EN

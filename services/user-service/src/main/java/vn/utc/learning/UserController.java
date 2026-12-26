package vn.utc.learning;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
class UserController {
    record Profile(String fullName) {}
    record Password(String oldPassword, String newPassword) {}
    record Role(String role) {}
    record Status(Boolean enabled) {}
    record Lookup(List<UUID> ids) {}
    private final UserService service;
    UserController(UserService service) { this.service = service; }

    @GetMapping("/me") User me() { return service.getById(CurrentUser.get().id()); }

    @PatchMapping("/me")
    User updateMe(@RequestBody Profile in) { return service.updateProfile(CurrentUser.get().id(), in.fullName()); }

    @PutMapping("/me/password") @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@RequestBody Password in) {
        service.changePassword(CurrentUser.get().id(), in.oldPassword(), in.newPassword());
    }

    @GetMapping @PreAuthorize(Roles.IS_ADMIN)
    Page<User> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(new Page.Request(page, size));
    }

    @GetMapping("/stats") @PreAuthorize(Roles.IS_ADMIN) UserService.Stats stats() { return service.stats(); }

    @PatchMapping("/{id}/role") @PreAuthorize(Roles.IS_ADMIN)
    User changeRole(@PathVariable UUID id, @RequestBody Role in) {
        return service.changeRole(CurrentUser.get().id(), id, in.role());
    }

    @PatchMapping("/{id}/status") @PreAuthorize(Roles.IS_ADMIN)
    User setStatus(@PathVariable UUID id, @RequestBody Status in) {
        return service.setEnabled(CurrentUser.get().id(), id, in.enabled());
    }

    @PostMapping("/lookup") @PreAuthorize(Roles.IS_STAFF)
    List<UserService.Summary> lookup(@RequestBody Lookup in) { return service.lookup(in.ids()); }
}

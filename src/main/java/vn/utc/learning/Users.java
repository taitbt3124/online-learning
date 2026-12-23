package vn.utc.learning;

import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user")
@ConditionalOnProperty(name="app.role", havingValue="user")
class Users {
    private final JdbcTemplate db;
    Users(JdbcTemplate db) { this.db=db; }
    record User(UUID id, String name, String role) {}
    record Create(String name, String role) {}
    @GetMapping List<User> all() {
        return db.query("SELECT * FROM users ORDER BY name", (r,n)->new User(r.getObject("id",UUID.class),r.getString("name"),r.getString("role")));
    }
    @GetMapping("/{id}") User get(@PathVariable UUID id) {
        return all().stream().filter(u->u.id().equals(id)).findFirst().orElseGet(()->ApiSupport.found(null));
    }
    @PostMapping User create(@RequestBody Create input) {
        ApiSupport.require(input.name()!=null && !input.name().isBlank(), "Tên bắt buộc");
        ApiSupport.require(input.role()!=null && Set.of("STUDENT","TEACHER","ADMIN").contains(input.role()), "Vai trò không hợp lệ");
        var user=new User(ApiSupport.id(),input.name(),input.role());
        db.update("INSERT INTO users VALUES (?,?,?)",user.id(),user.name(),user.role());
        return user;
    }
}

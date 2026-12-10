package ar.com.dimensiontech.gestion.admin;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/internal-assets")
public class InternalAssetsController {
    private final AuthService auth;
    private final JdbcTemplate jdbc;

    public InternalAssetsController(AuthService auth, JdbcTemplate jdbc) {
        this.auth = auth;
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Asset> list(@RequestHeader(value = "Authorization", required = false) String token,
                            @RequestParam UUID branchId) {
        authorize(token, branchId);
        return jdbc.query("""
                SELECT id, code, name, category FROM dimension_tech.internal_assets WHERE branch_id = ? ORDER BY code
                """, (rs, row) -> new Asset(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                Category.valueOf(rs.getString(4))), branchId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Asset register(@RequestHeader(value = "Authorization", required = false) String token,
                           @RequestBody @Valid NewAsset input) {
        var actor = authorize(token, input.branchId());
        UUID id = UUID.randomUUID();
        String code = input.code().strip().toUpperCase(java.util.Locale.ROOT);
        String name = input.name().strip();
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.internal_assets (id, branch_id, code, name, category, created_by)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, id, input.branchId(), code, name, input.category().name(), actor.userId());
        } catch (DuplicateKeyException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un activo interno con ese código en la sucursal.");
        }
        return new Asset(id, code, name, input.category());
    }

    private AuthService.SessionUser authorize(String token, UUID branchId) {
        var actor = auth.authenticate(token != null && token.startsWith("Bearer ") ? token.substring(7).trim() : null);
        auth.requireAdministrator(actor);
        auth.managementReportBranch(actor, branchId);
        if (!Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM dimension_tech.sucursales WHERE id = ?)", Boolean.class, branchId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La sucursal no existe.");
        }
        return actor;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    public enum Category { MOBILIARIO, EQUIPO_PERSONAL, OTRO }
    public record NewAsset(@NotNull UUID branchId, @NotBlank @Size(max = 40) String code,
                           @NotBlank @Size(max = 120) String name, @NotNull Category category) {}
    public record Asset(UUID id, String code, String name, Category category) {}
}

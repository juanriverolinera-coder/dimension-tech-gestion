package ar.com.dimensiontech.gestion.customers;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customers/{customerId}/account")
public class CustomerAccountController {
    private final CustomerAccountService accounts;
    private final AuthService auth;

    public CustomerAccountController(CustomerAccountService accounts, AuthService auth) {
        this.accounts = accounts;
        this.auth = auth;
    }

    @GetMapping
    public CustomerAccountService.CustomerAccount statement(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID customerId) {
        return accounts.statement(auth.authenticate(bearer(authorization)), customerId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }
}

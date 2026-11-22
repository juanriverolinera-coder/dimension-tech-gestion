package ar.com.dimensiontech.gestion.customers;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/customers")
public class CustomerController {
    private final CustomerService customers;
    private final AuthService auth;

    public CustomerController(CustomerService customers, AuthService auth) {
        this.customers = customers;
        this.auth = auth;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerService.Customer create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreateCustomerRequest request) {
        return customers.create(auth.authenticate(bearer(authorization)),
                new CustomerService.CreateCustomer(request.firstName(), request.lastName(),
                        request.documentType(), request.documentNumber(), request.documentCountry(),
                        request.email(), request.phone()));
    }


    @PutMapping("/{customerId}")
    public CustomerService.Customer update(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID customerId, @Valid @RequestBody CreateCustomerRequest request) {
        return customers.update(auth.authenticate(bearer(authorization)), customerId,
                new CustomerService.CreateCustomer(request.firstName(), request.lastName(),
                        request.documentType(), request.documentNumber(), request.documentCountry(),
                        request.email(), request.phone()));
    }

    @GetMapping
    public List<CustomerService.Customer> list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "50") int limit) {
        return customers.list(auth.authenticate(bearer(authorization)), search, limit);
    }

    @GetMapping("/{customerId}")
    public CustomerService.Customer get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID customerId) {
        return customers.get(auth.authenticate(bearer(authorization)), customerId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateCustomerRequest(@NotBlank @Size(max = 120) String firstName,
                                        @NotBlank @Size(max = 120) String lastName,
                                        @NotBlank @Size(max = 16) String documentType,
                                        @NotBlank @Size(max = 32) String documentNumber,
                                        @Size(min = 2, max = 2) String documentCountry,
                                        @Email @Size(max = 254) String email,
                                        @Size(max = 32) String phone) {}
}

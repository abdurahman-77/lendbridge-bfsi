package com.lendbridge.adapter.in.web;

import com.lendbridge.adapter.out.persistence.LoanApplicationRepository;
import com.lendbridge.application.SubmitApplicationService;
import com.lendbridge.domain.model.ApplicationStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/applications")
@Tag(name = "Loan applications")
public class LoanApplicationController {

    private static final java.util.regex.Pattern IDEMPOTENCY_KEY =
            java.util.regex.Pattern.compile("^[A-Za-z0-9_-]{8,128}$");

    private final SubmitApplicationService service;
    private final LoanApplicationRepository repository;

    public LoanApplicationController(SubmitApplicationService service, LoanApplicationRepository repository) {
        this.service = service;
        this.repository = repository;
    }

    @PostMapping
    @Operation(summary = "Submit a loan application and run it through KYC, bureau and disbursement")
    public ResponseEntity<ApplicationResponse> submit(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SubmitApplicationRequest request,
            Principal principal) {
        if (idempotencyKey != null && !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new IllegalArgumentException("Idempotency-Key must be 8-128 chars of [A-Za-z0-9_-]");
        }
        String actor = principal != null ? principal.getName() : "anonymous";
        SubmitApplicationService.Result result = service.submit(request.toCommand(), idempotencyKey, actor);
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status)
                .header("Location", "/api/v1/applications/" + result.application().getReference())
                .body(ApplicationResponse.of(result.application()));
    }

    @GetMapping("/{reference}")
    @Operation(summary = "Get an application with its status history")
    public ApplicationResponse get(@PathVariable String reference) {
        return ApplicationResponse.of(service.load(reference));
    }

    @GetMapping
    @Operation(summary = "List applications, optionally filtered by status")
    public Page<ApplicationResponse> list(@RequestParam(required = false) List<ApplicationStatus> status,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        Set<ApplicationStatus> filter = (status == null || status.isEmpty())
                ? EnumSet.allOf(ApplicationStatus.class) : EnumSet.copyOf(status);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return repository.findByStatusIn(filter, pageable).map(ApplicationResponse::of);
    }
}

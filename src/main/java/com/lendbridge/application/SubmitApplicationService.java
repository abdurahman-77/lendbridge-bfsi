package com.lendbridge.application;

import com.lendbridge.adapter.out.persistence.IdempotencyRecord;
import com.lendbridge.adapter.out.persistence.IdempotencyRecordRepository;
import com.lendbridge.adapter.out.persistence.LoanApplicationRepository;
import com.lendbridge.domain.exception.ApplicationNotFoundException;
import com.lendbridge.domain.exception.DuplicateApplicationException;
import com.lendbridge.domain.exception.IdempotencyConflictException;
import com.lendbridge.domain.model.Applicant;
import com.lendbridge.domain.model.ApplicationStatus;
import com.lendbridge.domain.model.LoanApplication;
import com.lendbridge.domain.model.Nic;
import com.lendbridge.security.crypto.PiiCryptoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/** Use case: intake (FR-01..05), then hands over to the orchestrator. */
@Service
public class SubmitApplicationService {

    private static final Logger log = LoggerFactory.getLogger(SubmitApplicationService.class);

    private final LoanApplicationRepository applications;
    private final IdempotencyRecordRepository idempotency;
    private final PiiCryptoService crypto;
    private final ReferenceGenerator references;
    private final LoanOrchestrator orchestrator;
    private final TransactionTemplate tx;

    public SubmitApplicationService(LoanApplicationRepository applications, IdempotencyRecordRepository idempotency,
                                    PiiCryptoService crypto, ReferenceGenerator references,
                                    LoanOrchestrator orchestrator, TransactionTemplate tx) {
        this.applications = applications;
        this.idempotency = idempotency;
        this.crypto = crypto;
        this.references = references;
        this.orchestrator = orchestrator;
        this.tx = tx;
    }

    public record Result(LoanApplication application, boolean replayed) {
    }

    public Result submit(SubmitApplicationCommand cmd, String idempotencyKey, String actor) {
        Nic nic = Nic.of(cmd.nic());
        String requestHash = sha256(canonical(cmd, nic));

        if (idempotencyKey != null) {
            Optional<IdempotencyRecord> prior = idempotency.findById(idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().getRequestHash().equals(requestHash)) {
                    throw new IdempotencyConflictException();
                }
                return new Result(load(prior.get().getApplicationReference()), true);
            }
        }

        String nicHash = crypto.blindIndex(nic.value());
        LoanApplication created = tx.execute(status -> {
            if (applications.existsByApplicantNicHashAndStatusIn(nicHash, ApplicationStatus.ACTIVE)) {
                throw new DuplicateApplicationException();
            }
            Applicant applicant = new Applicant(nic, nicHash, cmd.fullName().trim(), cmd.dateOfBirth(),
                    cmd.mobile(), cmd.email());
            LoanApplication app = LoanApplication.submit(references.next(), applicant, cmd.productCode(),
                    cmd.requestedAmount(), cmd.tenureMonths(), cmd.monthlyIncome(), actor);
            LoanApplication saved = applications.save(app);
            if (idempotencyKey != null) {
                idempotency.save(new IdempotencyRecord(idempotencyKey, requestHash, saved.getReference()));
            }
            return saved;
        });

        log.info("Application {} submitted for applicant {}", created.getReference(), nic.masked());
        return new Result(orchestrator.process(created.getReference()), false);
    }

    public LoanApplication load(String reference) {
        return applications.findByReference(reference)
                .orElseThrow(() -> new ApplicationNotFoundException(reference));
    }

    private static String canonical(SubmitApplicationCommand c, Nic nic) {
        return String.join("|", nic.value(), c.fullName().trim(), String.valueOf(c.dateOfBirth()), c.mobile(),
                String.valueOf(c.email()), c.monthlyIncome().stripTrailingZeros().toPlainString(),
                c.requestedAmount().stripTrailingZeros().toPlainString(), String.valueOf(c.tenureMonths()),
                c.productCode());
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

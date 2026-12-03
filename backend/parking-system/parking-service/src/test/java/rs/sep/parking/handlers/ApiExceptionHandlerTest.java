package rs.sep.parking.handlers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import rs.sep.parking.exceptions.PspUnavailableException;
import rs.sep.parking.exceptions.RuleViolationException;

import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void ruleViolationIs422WithCodeAndMessage() {
        ProblemDetail problem = handler.ruleViolation(
                new RuleViolationException("DURATION_STEP", "In the zone Z1 duration goes in steps of 15 min."));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT.value());
        assertThat(problem.getDetail()).isEqualTo("In the zone Z1 duration goes in steps of 15 min.");
        assertThat(problem.getProperties()).containsEntry("code", "DURATION_STEP");
    }

    @Test
    void pspOutageIs503WithGenericMessage() {
        ProblemDetail problem = handler.pspUnavailable(new PspUnavailableException("PSP answered 502"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(problem.getDetail()).isEqualTo("Payment service is temporarily unavailable. Please try again.");
    }

    @Test
    void pspOutageIsLoggedAsWarningWithReason(CapturedOutput output) {
        handler.pspUnavailable(new PspUnavailableException("PSP answered 502"));

        assertThat(output).contains("WARN").contains("Payment could not be started: PSP answered 502");
    }

    @Test
    void unreachablePspIsLoggedWithTheUnderlyingErrorType(CapturedOutput output) {
        handler.pspUnavailable(new PspUnavailableException("PSP is not reachable", new ConnectException("Connection refused")));

        assertThat(output).contains("Payment could not be started: PSP is not reachable (ConnectException)");
    }
}

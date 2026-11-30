package rs.sep.parking.handlers;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import rs.sep.parking.exceptions.RuleViolationException;

import static org.assertj.core.api.Assertions.assertThat;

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
}

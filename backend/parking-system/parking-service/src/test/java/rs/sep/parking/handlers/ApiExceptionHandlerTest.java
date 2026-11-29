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
                new RuleViolationException("DURATION_STEP", "U zoni Z1 trajanje ide u koracima od 15 min."));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT.value());
        assertThat(problem.getDetail()).isEqualTo("U zoni Z1 trajanje ide u koracima od 15 min.");
        assertThat(problem.getProperties()).containsEntry("code", "DURATION_STEP");
    }
}

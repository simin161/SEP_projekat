package rs.sep.psp.refund;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;
import rs.sep.psp.model.enums.AttemptStatus;
import rs.sep.psp.repository.PaymentAttemptRepository;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AttemptRefundJobTest {

    private static final UUID ATTEMPT_ID = UUID.randomUUID();
    private static final String PLUGIN_URL = "http://localhost:8083";

    @Mock
    PaymentAttemptRepository paymentAttemptRepository;

    @Mock
    PluginRefundClient pluginRefundClient;

    @InjectMocks
    AttemptRefundJob job;

    // u mockovanoj bazi je jedan attempt kome treba vratiti novac
    @BeforeEach
    void setUp() {
        given(paymentAttemptRepository.findRefundRequired())
                .willReturn(List.of(new RefundTarget(ATTEMPT_ID, PLUGIN_URL)));
    }

    @Test
    void refundedAttemptGetsStatusRefunded() {
        PluginRefundClient.Request request = new PluginRefundClient.Request(ATTEMPT_ID, ATTEMPT_ID);
        given(pluginRefundClient.refund(PLUGIN_URL, request))
                .willReturn(new PluginRefundClient.Response(ATTEMPT_ID, ATTEMPT_ID, "SUCCEEDED"));

        job.refundAttempts();

        verify(paymentAttemptRepository)
                .changeStatus(ATTEMPT_ID, AttemptStatus.REFUND_REQUIRED, AttemptStatus.REFUNDED);
    }

    @Test
    void attemptStaysForNextRunWhenPluginIsDown() {
        given(pluginRefundClient.refund(any(), any()))
                .willThrow(new ResourceAccessException("plugin is down"));

        job.refundAttempts();

        verify(paymentAttemptRepository, never()).changeStatus(any(), any(), any());
    }
}
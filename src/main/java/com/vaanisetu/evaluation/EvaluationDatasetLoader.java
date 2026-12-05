package com.vaanisetu.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaanisetu.model.VoiceEvent;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

@Component
public class EvaluationDatasetLoader {

    private final ObjectMapper objectMapper;

    public EvaluationDatasetLoader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public EvaluationDataset load(InputStream inputStream) {
        try {
            EvaluationDataset dataset =
                    objectMapper.readValue(inputStream, EvaluationDataset.class);

            validate(dataset);
            return dataset;

        } catch (IOException e) {
            throw new IllegalArgumentException("Unable to read evaluation dataset", e);
        }
    }

    private void validate(EvaluationDataset dataset) {
        Set<String> scenarioIds = new HashSet<>();

        for (EvaluationScenario scenario : dataset.scenarios()) {
            if (!scenarioIds.add(scenario.scenarioId())) {
                throw new IllegalArgumentException(
                        "Duplicate scenario ID: " + scenario.scenarioId()
                );
            }

            Set<String> eventIds = new HashSet<>();
            Set<String> expectedPairs = new HashSet<>();

            String tenantId = null;
            String callId = null;
            int previousSeq = -1;

            for (VoiceEvent event : scenario.events()) {
                if (!eventIds.add(event.eventId())) {
                    throw new IllegalArgumentException(
                            "Duplicate event ID in scenario " + scenario.scenarioId()
                    );
                }

                if (tenantId == null) {
                    tenantId = event.tenantId();
                    callId = event.callId();
                } else if (!tenantId.equals(event.tenantId())
                        || !callId.equals(event.callId())) {
                    throw new IllegalArgumentException(
                            "A scenario must contain events from one tenant and call"
                    );
                }

                if (event.seq() <= previousSeq) {
                    throw new IllegalArgumentException(
                            "Event sequence must be strictly increasing in "
                                    + scenario.scenarioId()
                    );
                }

                previousSeq = event.seq();
            }

            for (ExpectedViolation expected : scenario.expectedViolations()) {
                if (!eventIds.contains(expected.eventId())) {
                    throw new IllegalArgumentException(
                            "Expected violation references unknown event: "
                                    + expected.eventId()
                    );
                }

                String pair = expected.eventId() + ":" + expected.policyId();

                if (!expectedPairs.add(pair)) {
                    throw new IllegalArgumentException(
                            "Duplicate expected violation: " + pair
                    );
                }
            }
        }
    }
}

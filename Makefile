IMAGE := vaanisetu:1.0.0
CONTAINER := vaanisetu-app
PORT := 8080

.PHONY: test build run down

test:
	mvn -B test

build:
	docker build -t $(IMAGE) .

down:
	-docker rm -f $(CONTAINER) >/dev/null 2>&1

run: down build
	@echo "Starting $(CONTAINER) on port $(PORT)..."
	docker run -d --name $(CONTAINER) -p $(PORT):8080 $(IMAGE)
	@echo "Waiting for /api/health..."
	@sh -c 'i=0; until curl -sf http://localhost:$(PORT)/api/health >/dev/null 2>&1; do \
		i=$$((i+1)); if [ $$i -ge 60 ]; then echo "Health check timed out"; docker logs $(CONTAINER); exit 1; fi; \
		sleep 1; \
	done'
	@echo "Health OK. Running Phase 1 smoke check..."
	@curl -sf -X POST http://localhost:$(PORT)/api/events \
		-H "Content-Type: application/json" \
		-d '{"eventId":"evt-smoke-1","callId":"call-smoke-1","tenantId":"tenant-demo","agentId":"agent-1","seq":1,"speaker":"AGENT","eventType":"AGENT_SPEECH","timestamp":"2026-12-03T10:00:00Z","payload":{"text":"Your account balance is 45000 INR"},"schemaVersion":"1.0"}'
	@echo ""
	@echo "VaaniSetu Phase 1 smoke check complete."

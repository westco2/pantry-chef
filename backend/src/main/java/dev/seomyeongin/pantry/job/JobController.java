package dev.seomyeongin.pantry.job;

import dev.seomyeongin.pantry.ai.AiModelRepository;
import dev.seomyeongin.pantry.auth.AppUserPrincipal;
import dev.seomyeongin.pantry.common.ApiException;
import dev.seomyeongin.pantry.household.HouseholdService;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@RestController
public class JobController {

    private final AiJobRepository jobs;
    private final AiJobQueue queue;
    private final AiModelRepository models;
    private final HouseholdService households;
    private final ObjectMapper json;

    public JobController(AiJobRepository jobs, AiJobQueue queue, AiModelRepository models,
                         HouseholdService households, ObjectMapper json) {
        this.jobs = jobs;
        this.queue = queue;
        this.models = models;
        this.households = households;
        this.json = json;
    }

    public record JobResponse(Long id, AiJob.Type type, AiJob.Status status, String model, String promptVersion,
                              int attempts, Long latencyMs, Boolean outputValid, String error, JsonNode result,
                              Instant createdAt, Instant finishedAt, Integer ahead, Long estimatedWaitMs,
                              Long estimatedRunMs) {}

    /** 앱은 작업이 DONE · FAILED가 될 때까지 이 주소를 몇 초마다 확인한다. */
    @GetMapping("/api/jobs/{id}")
    @Transactional(readOnly = true)
    JobResponse get(@AuthenticationPrincipal AppUserPrincipal me, @PathVariable Long id) {
        AiJob job = jobs.findByIdAndHouseholdId(id, households.requireHouseholdId(me.id()))
                .orElseThrow(() -> ApiException.notFound("JOB_NOT_FOUND", "작업을 찾을 수 없어요"));
        String model = models.findById(job.getModelId()).map(m -> m.getName()).orElse(null);
        JsonNode result = job.getResult() == null ? null : json.readTree(job.getResult());
        boolean waiting = job.getStatus() == AiJob.Status.QUEUED || job.getStatus() == AiJob.Status.RUNNING;
        AiJobQueue.Position pos = waiting ? queue.position(job) : null;
        return new JobResponse(job.getId(), job.getType(), job.getStatus(), model, job.getPromptVersion(),
                job.getAttempts(), job.getLatencyMs(), job.getOutputValid(), job.getError(), result,
                job.getCreatedAt(), job.getFinishedAt(), pos == null ? null : pos.ahead(),
                pos == null ? null : pos.estimatedWaitMs(), pos == null ? null : pos.estimatedRunMs());
    }
}

package dev.cloudrun.api;

import dev.cloudrun.config.CloudrunProperties;
import dev.cloudrun.job.Job;
import dev.cloudrun.port.ArtifactStore;

/**
 * Result served from the S3 artifacts written by the instance bootstrap; inline
 * output is clipped at the configured limit and the full copy stays in S3.
 */
public record JobResultView(
        String status,
        Integer exitCode,
        String stdout,
        String stderr,
        boolean truncated,
        String artifactPrefix
) {
    public static JobResultView from(Job job, ArtifactStore artifacts, int maxInlineBytes) {
        String stdout = artifacts.read(job.id(), ArtifactStore.STDOUT).orElse("");
        String stderr = artifacts.read(job.id(), ArtifactStore.STDERR).orElse("");
        boolean truncated = stdout.length() > maxInlineBytes || stderr.length() > maxInlineBytes;
        return new JobResultView(job.status().name(), job.exitCode(),
                clip(stdout, maxInlineBytes), clip(stderr, maxInlineBytes), truncated, job.resultPrefix());
    }

    private static String clip(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}

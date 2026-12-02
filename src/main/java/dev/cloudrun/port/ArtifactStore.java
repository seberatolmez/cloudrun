package dev.cloudrun.port;

import java.util.Optional;
import java.util.UUID;

/** Port for storing job artifacts: the script plus the result files written by the instance. */
public interface ArtifactStore {

    String STDOUT = "stdout";
    String STDERR = "stderr";
    String EXIT_CODE = "exit_code";

    default String scriptKey(UUID jobId) {
        return "jobs/" + jobId + "/script.py";
    }

    default String resultKey(UUID jobId, String file) {
        return "jobs/" + jobId + "/" + file;
    }

    void uploadScript(UUID jobId, String script);

    void uploadResult(UUID jobId, String file, String content);

    /** Reads a result artifact, empty when it does not exist. */
    Optional<String> read(UUID jobId, String file);
}

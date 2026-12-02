package dev.cloudrun.aws;

import dev.cloudrun.config.CloudrunProperties;
import dev.cloudrun.port.RemoteExecutor.CommandResult;
import dev.cloudrun.port.RemoteExecutor.Status;
import dev.cloudrun.testsupport.Floci;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SsmRemoteExecutorTest {

    private Ec2InstanceProvisioner provisioner;
    private SsmRemoteExecutor executor;
    private S3Client s3;
    private CloudrunProperties props;
    private String instanceId;

    @BeforeAll
    void provisionInstance() {
        Floci.assumeRunning();
        props = Floci.props();
        provisioner = new Ec2InstanceProvisioner(Floci.ec2(), props);
        executor = new SsmRemoteExecutor(Floci.ssm(), props);
        s3 = Floci.s3();
        ensureBucket();

        provisioner.listManaged().forEach(provisioner::terminate);
        instanceId = provisioner.provision(UUID.randomUUID(), 1);
        executor.awaitReady(instanceId, Duration.ofSeconds(120));
    }

    @AfterAll
    void cleanUp() {
        if (provisioner != null) {
            provisioner.listManaged().forEach(provisioner::terminate);
            assertThat(provisioner.listManaged()).isEmpty();
        }
    }

    @Test
    void successfulScriptUploadsItsArtifactsToS3() {
        UUID jobId = UUID.randomUUID();
        CommandResult result = run(jobId, "print('hello from the instance')", 60, 60);

        // The bootstrap redirects output to files, so the invocation stdout itself stays empty
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
        assertThat(artifact(jobId, "exit_code").trim()).isEqualTo("0");
        assertThat(artifact(jobId, "stdout")).contains("hello from the instance");
    }

    @Test
    void failingScriptUploadsItsExitCodeAndStderr() {
        UUID jobId = UUID.randomUUID();
        CommandResult result = run(jobId, "import sys\nprint('boom', file=sys.stderr)\nsys.exit(3)", 60, 60);

        // The bootstrap shell command exits cleanly; only the exit_code file knows the script failed
        assertThat(result.status()).isEqualTo(Status.SUCCESS);
        assertThat(artifact(jobId, "exit_code").trim()).isEqualTo("3");
        assertThat(artifact(jobId, "stderr")).contains("boom");
    }

    @Test
    void deadlineCancelsLongRunningScriptAndReportsTimedOut() {
        UUID jobId = UUID.randomUUID();
        CommandResult result = run(jobId, "import time\ntime.sleep(120)", 120, 3);

        assertThat(result.status()).isEqualTo(Status.TIMED_OUT);
    }

    private CommandResult run(UUID jobId, String script, int scriptTimeoutSeconds, int deadlineSeconds) {
        String key = "jobs/" + jobId + "/script.py";
        s3.putObject(b -> b.bucket(props.aws().bucket()).key(key), RequestBody.fromString(script));
        String commandId = executor.start(instanceId, jobId, key, scriptTimeoutSeconds);
        return executor.await(instanceId, commandId, Instant.now().plusSeconds(deadlineSeconds));
    }

    private String artifact(UUID jobId, String name) {
        try {
            var object = s3.getObject(b -> b.bucket(props.aws().bucket()).key("jobs/" + jobId + "/" + name));
            return new String(object.readAllBytes(), StandardCharsets.UTF_8);
        } catch (NoSuchKeyException e) {
            return null;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void ensureBucket() {
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(props.aws().bucket()).build());
        } catch (NoSuchBucketException e) {
            s3.createBucket(b -> b.bucket(props.aws().bucket()));
        }
    }
}

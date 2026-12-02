package dev.cloudrun.aws;

import dev.cloudrun.config.CloudrunProperties;
import dev.cloudrun.port.ArtifactStore;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

@Component
public class S3ArtifactStore implements ArtifactStore {

    private final S3Client s3;
    private final String bucket;

    public S3ArtifactStore(S3Client s3, CloudrunProperties props) {
        this.s3 = s3;
        this.bucket = props.aws().bucket();
    }

    @Override
    public void uploadScript(UUID jobId, String script) {
        s3.putObject(builder -> builder.bucket(bucket).key(scriptKey(jobId)),
                RequestBody.fromString(script, StandardCharsets.UTF_8));
    }

    @Override
    public void uploadResult(UUID jobId, String file, String content) {
        s3.putObject(builder -> builder.bucket(bucket).key(resultKey(jobId, file)),
                RequestBody.fromString(content, StandardCharsets.UTF_8));
    }

    @Override
    public Optional<String> read(UUID jobId, String file) {
        try {
            var object = s3.getObject(builder -> builder.bucket(bucket).key(resultKey(jobId, file)));
            return Optional.of(new String(object.readAllBytes(), StandardCharsets.UTF_8));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException("Failed to read " + resultKey(jobId, file), e);
        }
    }
}

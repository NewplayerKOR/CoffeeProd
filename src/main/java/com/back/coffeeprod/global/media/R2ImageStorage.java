package com.back.coffeeprod.global.media;

import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import jakarta.annotation.PreDestroy;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Set;

@Component
public class R2ImageStorage implements ImageStorage {
    private static final int MAX_JPEG_BYTES = 5 * 1024 * 1024;
    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    private final String bucket;
    private final URI publicBase;
    private final S3Client client;

    public R2ImageStorage(Environment environment) {
        String endpoint = environment.getProperty("R2_IMAGE_ENDPOINT", "");
        String publicUrl = environment.getProperty("R2_IMAGE_PUBLIC_BASE_URL", "");
        bucket = environment.getProperty("R2_IMAGE_BUCKET", "");
        String key = environment.getProperty("R2_IMAGE_ACCESS_KEY_ID", "");
        String secret = environment.getProperty("R2_IMAGE_SECRET_ACCESS_KEY", "");
        if (endpoint.isBlank() || publicUrl.isBlank() || bucket.isBlank() || key.isBlank() || secret.isBlank()) {
            publicBase = null;
            client = null;
            return;
        }

        URI endpointUri = URI.create(endpoint);
        if (!ALLOWED_SCHEMES.contains(endpointUri.getScheme()) || endpointUri.getHost() == null
                || endpointUri.getUserInfo() != null) {
            throw new IllegalArgumentException("R2 이미지 저장소 엔드포인트 형식을 확인해 주세요.");
        }
        publicBase = URI.create(publicUrl);
        if (!"https".equals(publicBase.getScheme()) || publicBase.getHost() == null
                || publicBase.getUserInfo() != null || publicBase.getQuery() != null || publicBase.getFragment() != null
                || !(publicBase.getPath().isEmpty() || publicBase.getPath().equals("/"))) {
            throw new IllegalArgumentException("R2 이미지 공개 주소에는 HTTPS 도메인을 지정해 주세요.");
        }
        client = S3Client.builder().endpointOverride(endpointUri).region(Region.of("auto"))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true)
                        .chunkedEncodingEnabled(false).build())
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(key, secret)))
                .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(3))
                        .socketTimeout(Duration.ofSeconds(5)))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(12))
                        .apiCallAttemptTimeout(Duration.ofSeconds(6)))
                .build();
    }

    @Override
    public boolean enabled(ImageKind kind) {
        return client != null;
    }

    @Override
    public String publicUrl(ImageKind kind, String key) {
        return publicBase != null && kind.ownsKey(key) ? publicBase.resolve("/" + key).toString() : null;
    }

    @Override
    public void put(ImageKind kind, String key, byte[] jpeg) {
        requireImageKey(kind, key);
        try {
            client.putObject(request -> request.bucket(bucket).key(key).contentType("image/jpeg")
                            .cacheControl("no-store"),
                    RequestBody.fromBytes(jpeg));
        } catch (SdkException e) {
            throw unavailable();
        }
    }

    @Override
    public byte[] read(ImageKind kind, String key) {
        requireImageKey(kind, key);
        try (var response = client.getObject(request -> request.bucket(bucket).key(key))) {
            byte[] jpeg = response.readNBytes(MAX_JPEG_BYTES + 1);
            if (jpeg.length == 0 || jpeg.length > MAX_JPEG_BYTES) {
                response.abort();
                throw unavailable();
            }
            return jpeg;
        } catch (SdkException | IOException e) {
            throw unavailable();
        }
    }

    @Override
    public void delete(ImageKind kind, String key) {
        requireImageKey(kind, key);
        try {
            client.deleteObject(request -> request.bucket(bucket).key(key));
        } catch (SdkException e) {
            throw unavailable();
        }
    }

    @Override
    public ObjectPage list(ImageKind kind, String cursor) {
        requireClient();
        try {
            var page = client.listObjectsV2(request -> request.bucket(bucket).prefix(kind.prefix())
                    .maxKeys(100).continuationToken(cursor));
            var objects = page.contents().stream().map(object -> new StoredObject(object.key(), object.lastModified())).toList();
            return new ObjectPage(objects, page.nextContinuationToken());
        } catch (SdkException e) {
            throw unavailable();
        }
    }

    private void requireImageKey(ImageKind kind, String key) {
        requireClient();
        if (!kind.ownsKey(key)) {
            throw unavailable();
        }
    }

    private void requireClient() {
        if (client == null) {
            throw unavailable();
        }
    }

    private CustomException unavailable() {
        return new CustomException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
    }

    @PreDestroy
    void close() {
        if (client != null) {
            client.close();
        }
    }
}

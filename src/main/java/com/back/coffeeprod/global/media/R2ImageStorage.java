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
import java.util.EnumMap;
import java.util.Set;

@Component
public class R2ImageStorage implements ImageStorage {
    private static final int MAX_JPEG_BYTES = 5 * 1024 * 1024;
    private record Bucket(String name, S3Client client) {
    }

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");
    private final EnumMap<ImageKind, Bucket> buckets = new EnumMap<>(ImageKind.class);

    public R2ImageStorage(Environment environment) {
        String endpoint = environment.getProperty("R2_IMAGE_ENDPOINT", "");
        for (var kind : ImageKind.values()) {
            String prefix = "R2_" + kind.name() + "_IMAGE_";
            String bucket = environment.getProperty(prefix + "BUCKET", "");
            String key = environment.getProperty(prefix + "ACCESS_KEY_ID", "");
            String secret = environment.getProperty(prefix + "SECRET_ACCESS_KEY", "");
            if (!endpoint.isBlank() && !bucket.isBlank() && !key.isBlank() && !secret.isBlank()) {
                URI endpointUri = URI.create(endpoint);
                if (!ALLOWED_SCHEMES.contains(endpointUri.getScheme()) || endpointUri.getHost() == null
                        || endpointUri.getUserInfo() != null) {
                    throw new IllegalArgumentException("R2 이미지 저장소 엔드포인트 형식을 확인해 주세요.");
                }
                var client = S3Client.builder().endpointOverride(endpointUri).region(Region.of("auto"))
                        .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true)
                                .chunkedEncodingEnabled(false).build())
                        .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                        .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(key, secret)))
                        .httpClientBuilder(UrlConnectionHttpClient.builder().connectionTimeout(Duration.ofSeconds(3))
                                .socketTimeout(Duration.ofSeconds(5)))
                        .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(12))
                                .apiCallAttemptTimeout(Duration.ofSeconds(6)))
                        .build();
                buckets.put(kind, new Bucket(bucket, client));
            }
        }
        if (buckets.size() == 2 && buckets.get(ImageKind.PROFILE).name().equals(buckets.get(ImageKind.REVIEW).name())) {
            close();
            throw new IllegalArgumentException("프로필 사진과 리뷰 사진에는 별도 버킷이 필요합니다.");
        }
    }

    @Override
    public boolean enabled(ImageKind kind) {
        return buckets.containsKey(kind);
    }

    @Override
    public void put(ImageKind kind, String key, byte[] jpeg) {
        var bucket = bucket(kind);
        try {
            bucket.client().putObject(request -> request.bucket(bucket.name()).key(key).contentType("image/jpeg"),
                    RequestBody.fromBytes(jpeg));
        } catch (SdkException e) {
            throw unavailable();
        }
    }

    @Override
    public byte[] read(ImageKind kind, String key) {
        var bucket = bucket(kind);
        try (var response = bucket.client().getObject(request -> request.bucket(bucket.name()).key(key))) {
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
        var bucket = bucket(kind);
        try {
            bucket.client().deleteObject(request -> request.bucket(bucket.name()).key(key));
        } catch (SdkException e) {
            throw unavailable();
        }
    }

    @Override
    public ObjectPage list(ImageKind kind, String cursor) {
        var bucket = bucket(kind);
        try {
            var page = bucket.client().listObjectsV2(request -> request.bucket(bucket.name()).prefix(kind.prefix())
                    .maxKeys(100).continuationToken(cursor));
            var objects = page.contents().stream().map(object -> new StoredObject(object.key(), object.lastModified())).toList();
            return new ObjectPage(objects, page.nextContinuationToken());
        } catch (SdkException e) {
            throw unavailable();
        }
    }

    private Bucket bucket(ImageKind kind) {
        var bucket = buckets.get(kind);
        if (bucket == null) {
            throw unavailable();
        }
        return bucket;
    }

    private CustomException unavailable() {
        return new CustomException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
    }

    @PreDestroy
    void close() {
        buckets.values().forEach(bucket -> bucket.client().close());
    }
}

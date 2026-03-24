package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class EngineClient {
    private static final Logger log = LoggerFactory.getLogger(EngineClient.class);
    public record EngineProcessResult(String jobId, String outputName, String outputMime, int qcSuspectFrames) {}
    public record EngineFrameResult(String framePngBase64, int width, int height) {}
    public record DownloadPayload(byte[] bytes, String filename, String mime) {}
    public record DownloadStreamPayload(InputStream stream, String filename, String mime, long contentLength) {}

    private static final Pattern CONTENT_DISPOSITION_FILENAME =
        Pattern.compile("filename\\*?=(?:UTF-8''|\\\")?([^\\\";]+)");
    private static final Duration ENGINE_FRAME_TIMEOUT = Duration.ofSeconds(45);
    private static final Duration ENGINE_PREWARM_TIMEOUT = Duration.ofMinutes(3);

    private final AppProperties appProperties;
    private final WebClient webClient;
    private final HttpClient downloadHttpClient;
    private final Duration engineProcessTimeout;

    public EngineClient(AppProperties appProperties) {
        this.appProperties = appProperties;
        this.webClient = WebClient.builder().baseUrl(appProperties.getEngine().getBaseUrl()).build();
        this.downloadHttpClient = HttpClient.newBuilder().build();
        int timeoutSec = Math.max(60, appProperties.getEngine().getProcessTimeoutSec());
        this.engineProcessTimeout = Duration.ofSeconds(timeoutSec);
    }

    public EngineProcessResult processImage(
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        boolean watermarkEnabled
    ) {
        return process(
            "/v1/process/image",
            file,
            quality,
            bgColor,
            keepMaskDataUrl,
            eraseMaskDataUrl,
            watermarkEnabled,
            null,
            null
        );
    }

    public EngineProcessResult processVideo(
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        boolean watermarkEnabled,
        Double clipStartSec,
        Double clipEndSec
    ) {
        return process(
            "/v1/process/video",
            file,
            quality,
            bgColor,
            keepMaskDataUrl,
            eraseMaskDataUrl,
            watermarkEnabled,
            clipStartSec,
            clipEndSec
        );
    }

    private EngineProcessResult process(
        String path,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        boolean watermarkEnabled,
        Double clipStartSec,
        Double clipEndSec
    ) {
        Instant startedAt = Instant.now();
        log.info(
            "engine.process.start path={} quality={} bgColor={} watermark={} clipStartSec={} clipEndSec={} fileName={} fileSize={}",
            path,
            quality,
            bgColor,
            watermarkEnabled,
            clipStartSec,
            clipEndSec,
            file == null ? null : file.getOriginalFilename(),
            file == null ? null : file.getSize()
        );
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("quality", quality == null ? "ultra" : quality);
        builder.part("bg_color", bgColor == null ? "transparent" : bgColor);
        builder.part("watermark_enabled", String.valueOf(watermarkEnabled));
        if (keepMaskDataUrl != null && !keepMaskDataUrl.isBlank()) {
            builder.part("keep_mask_data_url", keepMaskDataUrl);
        }
        if (eraseMaskDataUrl != null && !eraseMaskDataUrl.isBlank()) {
            builder.part("erase_mask_data_url", eraseMaskDataUrl);
        }
        if (clipStartSec != null) {
            builder.part("clip_start_sec", String.valueOf(clipStartSec));
        }
        if (clipEndSec != null) {
            builder.part("clip_end_sec", String.valueOf(clipEndSec));
        }
        try {
            InputStreamResource resource = new InputStreamResource(file.getInputStream()) {
                @Override
                public String getFilename() {
                    return file.getOriginalFilename();
                }

                @Override
                public long contentLength() {
                    return file.getSize();
                }
            };
            builder.part("file", resource)
                .header(HttpHeaders.CONTENT_TYPE, file.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : file.getContentType());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot read uploaded file.");
        }

        Map<?, ?> response;
        try {
            response = webClient.post()
                .uri(path)
                .header("X-Engine-Token", appProperties.getEngine().getSharedToken())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(builder.build()))
                .retrieve()
                .bodyToMono(Map.class)
                .timeout(engineProcessTimeout)
                .onErrorMap(WebClientResponseException.class, this::mapEngineError)
                .onErrorMap(
                    ex -> !(ex instanceof ResponseStatusException),
                    ex -> new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine processing failed: " + ex.getMessage())
                )
                .block();
        } catch (RuntimeException ex) {
            log.warn(
                "engine.process.failed path={} elapsedMs={} reason={}",
                path,
                Duration.between(startedAt, Instant.now()).toMillis(),
                ex.getMessage()
            );
            throw ex;
        }

        if (response == null || response.get("job_id") == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine returned invalid response.");
        }
        Object qcObj = response.get("qc_suspect_frames");
        int qc = 0;
        if (qcObj != null) {
            qc = Integer.parseInt(String.valueOf(qcObj));
        }
        EngineProcessResult out = new EngineProcessResult(
            String.valueOf(response.get("job_id")),
            String.valueOf(response.get("output_name")),
            String.valueOf(response.get("output_mime")),
            qc
        );
        log.info(
            "engine.process.done path={} elapsedMs={} engineJobId={} outputName={} qcSuspectFrames={}",
            path,
            Duration.between(startedAt, Instant.now()).toMillis(),
            out.jobId(),
            out.outputName(),
            out.qcSuspectFrames()
        );
        return out;
    }

    public EngineFrameResult extractFrame(MultipartFile file, double timeSec) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("time_sec", String.valueOf(timeSec));
        try {
            InputStreamResource resource = new InputStreamResource(file.getInputStream()) {
                @Override
                public String getFilename() {
                    return file.getOriginalFilename();
                }

                @Override
                public long contentLength() {
                    return file.getSize();
                }
            };
            builder.part("file", resource)
                .header(HttpHeaders.CONTENT_TYPE, file.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : file.getContentType());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot read uploaded file.");
        }
        Map<?, ?> response = webClient.post()
            .uri("/v1/frame/extract")
            .header("X-Engine-Token", appProperties.getEngine().getSharedToken())
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(BodyInserters.fromMultipartData(builder.build()))
            .retrieve()
            .bodyToMono(Map.class)
            .timeout(ENGINE_FRAME_TIMEOUT)
            .onErrorMap(WebClientResponseException.class, this::mapEngineError)
            .onErrorMap(
                ex -> !(ex instanceof ResponseStatusException),
                ex -> new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine frame extraction failed.")
            )
            .block();
        if (response == null || response.get("frame_png_base64") == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine frame response invalid.");
        }
        return new EngineFrameResult(
            String.valueOf(response.get("frame_png_base64")),
            Integer.parseInt(String.valueOf(response.get("width"))),
            Integer.parseInt(String.valueOf(response.get("height")))
        );
    }

    public void prewarm(String quality) {
        String normalized = "balanced".equalsIgnoreCase(quality) ? "balanced" : "ultra";
        webClient.post()
            .uri(uriBuilder -> uriBuilder.path("/v1/prewarm").queryParam("quality", normalized).build())
            .header("X-Engine-Token", appProperties.getEngine().getSharedToken())
            .retrieve()
            .bodyToMono(Void.class)
            .timeout(ENGINE_PREWARM_TIMEOUT)
            .onErrorMap(WebClientResponseException.class, this::mapEngineError)
            .onErrorMap(
                ex -> !(ex instanceof ResponseStatusException),
                ex -> new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine prewarm failed: " + ex.getMessage())
            )
            .block();
    }

    public DownloadPayload downloadJob(String engineJobId) {
        DownloadStreamPayload streamPayload = downloadJobStream(engineJobId);
        try (InputStream in = streamPayload.stream()) {
            byte[] bytes = in.readAllBytes();
            if (bytes.length == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine output is empty.");
            }
            return new DownloadPayload(bytes, streamPayload.filename(), streamPayload.mime());
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Cannot read output stream from engine.");
        }
    }

    public DownloadStreamPayload downloadJobStream(String engineJobId) {
        try {
            URI downloadUri = engineDownloadUri(engineJobId);
            HttpRequest request = HttpRequest.newBuilder()
                .uri(downloadUri)
                .header("X-Engine-Token", appProperties.getEngine().getSharedToken())
                .header(HttpHeaders.ACCEPT, "*/*")
                .GET()
                .build();

            HttpResponse<InputStream> response = downloadHttpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                try (InputStream err = response.body()) {
                    err.readNBytes(1024);
                }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Cannot download output from engine.");
            }

            String filename = extractFilename(response.headers().firstValue(HttpHeaders.CONTENT_DISPOSITION).orElse(""));
            String mime = response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElse(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            long length = response.headers().firstValueAsLong(HttpHeaders.CONTENT_LENGTH).orElse(-1L);
            return new DownloadStreamPayload(response.body(), filename, mime, length);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Cannot download output from engine.");
        }
    }

    private URI engineDownloadUri(String engineJobId) {
        String base = appProperties.getEngine().getBaseUrl();
        if (base == null || base.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine base URL is missing.");
        }
        String normalized = base.replaceAll("/+$", "");
        return URI.create(normalized + "/v1/jobs/" + engineJobId + "/download");
    }

    private String extractFilename(String contentDisposition) {
        if (contentDisposition == null || contentDisposition.isBlank()) {
            return "output.bin";
        }
        Matcher matcher = CONTENT_DISPOSITION_FILENAME.matcher(contentDisposition);
        if (!matcher.find()) {
            return "output.bin";
        }
        String raw = matcher.group(1).trim();
        String decoded = URLDecoder.decode(raw, StandardCharsets.UTF_8);
        return decoded.isBlank() ? "output.bin" : decoded;
    }

    private ResponseStatusException mapEngineError(WebClientResponseException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        String body = ex.getResponseBodyAsString();
        String reason = (body == null || body.isBlank()) ? ex.getStatusText() : body;
        if (status != null && status.is4xxClientError()) {
            return new ResponseStatusException(status, "Engine rejected request: " + reason);
        }
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Engine processing failed: " + reason);
    }
}

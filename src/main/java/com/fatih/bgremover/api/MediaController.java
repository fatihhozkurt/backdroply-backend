package com.fatih.bgremover.api;

import com.fatih.bgremover.config.CurrentUser;
import com.fatih.bgremover.service.EngineClient;
import com.fatih.bgremover.service.MediaService;
import com.fatih.bgremover.service.UserService;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/media")
@Validated
public class MediaController {
    public record ProcessResponse(
        Long jobId,
        String mediaType,
        String outputName,
        String downloadUrl,
        int qcSuspectFrames,
        int tokenBalance,
        String upsellMessage,
        boolean storedInMyMedia
    ) {}
    public record FrameResponse(String frameDataUrl, int width, int height) {}
    public record MyMediaItem(Long jobId, String mediaType, String outputName, String createdAt) {}

    private final UserService userService;
    private final MediaService mediaService;

    public MediaController(UserService userService, MediaService mediaService) {
        this.userService = userService;
        this.mediaService = mediaService;
    }

    @PostMapping(value = "/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProcessResponse processImage(
        Authentication authentication,
        @RequestPart("file") MultipartFile file,
        @RequestPart(value = "quality", required = false) String quality,
        @RequestPart(value = "bgColor", required = false) String bgColor,
        @RequestPart(value = "keepMaskDataUrl", required = false) String keepMaskDataUrl,
        @RequestPart(value = "eraseMaskDataUrl", required = false) String eraseMaskDataUrl
    ) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        var result = mediaService.processImage(user, file, normalizeQuality(quality), normalizeBgColor(bgColor), keepMaskDataUrl, eraseMaskDataUrl);
        return new ProcessResponse(
            result.jobId(),
            result.mediaType(),
            result.outputName(),
            "/api/v1/media/jobs/" + result.jobId() + "/download",
            result.qcSuspectFrames(),
            result.tokenBalance(),
            "Enjoyed it? Buy tokens to continue processing.",
            result.storedInObjectStorage()
        );
    }

    @PostMapping(value = "/video", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ProcessResponse processVideo(
        Authentication authentication,
        @RequestPart("file") MultipartFile file,
        @RequestPart(value = "quality", required = false) String quality,
        @RequestPart(value = "bgColor", required = false) String bgColor,
        @RequestPart(value = "keepMaskDataUrl", required = false) String keepMaskDataUrl,
        @RequestPart(value = "eraseMaskDataUrl", required = false) String eraseMaskDataUrl
    ) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        var result = mediaService.processVideo(user, file, normalizeQuality(quality), normalizeBgColor(bgColor), keepMaskDataUrl, eraseMaskDataUrl);
        return new ProcessResponse(
            result.jobId(),
            result.mediaType(),
            result.outputName(),
            "/api/v1/media/jobs/" + result.jobId() + "/download",
            result.qcSuspectFrames(),
            result.tokenBalance(),
            "Enjoyed it? Buy tokens to continue processing.",
            result.storedInObjectStorage()
        );
    }

    @PostMapping(value = "/video/frame", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public FrameResponse extractFrame(
        Authentication authentication,
        @RequestPart("file") MultipartFile file,
        @RequestPart(value = "timeSec", required = false) String timeSec
    ) {
        userService.currentPrincipal(authentication);
        double parsedTime = 0.0;
        if (timeSec != null && !timeSec.isBlank()) {
            try {
                parsedTime = Double.parseDouble(timeSec);
            } catch (NumberFormatException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid timeSec value.");
            }
        }
        EngineClient.EngineFrameResult frame = mediaService.extractVideoFrame(file, parsedTime);
        String dataUrl = "data:image/png;base64," + frame.framePngBase64();
        return new FrameResponse(dataUrl, frame.width(), frame.height());
    }

    @GetMapping("/jobs/{jobId}/download")
    public ResponseEntity<StreamingResponseBody> download(Authentication authentication, @PathVariable Long jobId) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        MediaService.DownloadResult payload = mediaService.downloadByJob(user, jobId);
        String filename = payload.outputName();
        MediaType mime = MediaType.parseMediaType(payload.mimeType());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mime);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        if (payload.contentLength() > 0) {
            headers.setContentLength(payload.contentLength());
        }
        StreamingResponseBody body = outputStream -> {
            try (var in = payload.stream()) {
                in.transferTo(outputStream);
            }
        };
        return ResponseEntity.ok().headers(headers).body(body);
    }

    @GetMapping("/my-media")
    public List<MyMediaItem> myMedia(Authentication authentication) {
        CurrentUser principal = userService.currentPrincipal(authentication);
        var user = userService.requireUser(principal.getUserId());
        return mediaService.myMedia(user).stream()
            .map(job -> new MyMediaItem(
                job.getId(),
                job.getMediaType().name().toLowerCase(),
                job.getOutputName(),
                job.getCreatedAt().toString()
            ))
            .toList();
    }

    private String normalizeQuality(String quality) {
        return "ultra".equalsIgnoreCase(quality) ? "ultra" : "balanced";
    }

    private String normalizeBgColor(String bgColor) {
        if (bgColor == null || bgColor.isBlank()) {
            return "transparent";
        }
        return bgColor;
    }
}

package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.RuntimeSetting;
import com.fatih.bgremover.repo.RuntimeSettingRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RuntimeSettingsService {
    public static final String KEY_DEFAULT_USER_TOKENS = "defaults.user_tokens";
    public static final String KEY_TOKEN_COST_BALANCED = "defaults.token_cost_balanced";
    public static final String KEY_TOKEN_COST_ULTRA = "defaults.token_cost_ultra";
    public static final String KEY_UPLOAD_MAX_IMAGE_MB = "upload.max_image_mb";
    public static final String KEY_UPLOAD_MAX_VIDEO_MB = "upload.max_video_mb";
    public static final String KEY_QUEUE_MAX_DEPTH = "queue.max_depth";
    public static final String KEY_QUEUE_ETA_SECONDS_IMAGE = "queue.eta_seconds_image";
    public static final String KEY_QUEUE_ETA_SECONDS_VIDEO = "queue.eta_seconds_video";
    public static final String KEY_QUEUE_ETA_MIN_SECONDS = "queue.eta_min_seconds";
    public static final String KEY_STALE_JOB_REFUND_MINUTES = "defaults.stale_job_refund_minutes";

    public enum SettingType {
        INT,
        BOOLEAN,
        STRING
    }

    public record SettingDefinition(
        String key,
        String label,
        String description,
        String category,
        SettingType type,
        String defaultValue,
        Integer minValue,
        Integer maxValue,
        boolean runtimeEffective,
        boolean requiresRestart
    ) {}

    public record SettingView(
        String key,
        String label,
        String description,
        String category,
        String type,
        String value,
        String defaultValue,
        Integer minValue,
        Integer maxValue,
        boolean runtimeEffective,
        boolean requiresRestart,
        long updatedAtEpochMs,
        String updatedBy
    ) {}

    public record SettingUpdate(String key, String value) {}

    private static final long CACHE_TTL_MS = 5000L;

    private final RuntimeSettingRepository runtimeSettingRepository;
    private final AdminAuditService adminAuditService;
    private final Map<String, SettingDefinition> definitions;
    private final ConcurrentMap<String, RuntimeSetting> cacheRows = new ConcurrentHashMap<>();
    private volatile long cacheLoadedAtMs = 0L;

    public RuntimeSettingsService(
        AppProperties appProperties,
        RuntimeSettingRepository runtimeSettingRepository,
        AdminAuditService adminAuditService
    ) {
        this.runtimeSettingRepository = runtimeSettingRepository;
        this.adminAuditService = adminAuditService;
        this.definitions = Collections.unmodifiableMap(buildDefinitions(appProperties));
    }

    @Transactional(readOnly = true)
    public List<SettingView> listSettings() {
        Map<String, RuntimeSetting> rows = snapshotRows();
        List<SettingView> out = new ArrayList<>();
        for (SettingDefinition def : definitions.values()) {
            RuntimeSetting row = rows.get(def.key());
            String value = row == null ? def.defaultValue() : trim(row.getSettingValue());
            out.add(new SettingView(
                def.key(),
                def.label(),
                def.description(),
                def.category(),
                def.type().name().toLowerCase(Locale.ROOT),
                value,
                def.defaultValue(),
                def.minValue(),
                def.maxValue(),
                def.runtimeEffective(),
                def.requiresRestart(),
                row == null || row.getUpdatedAt() == null ? 0L : row.getUpdatedAt().toEpochMilli(),
                row == null ? null : row.getUpdatedBy()
            ));
        }
        return out;
    }

    @Transactional
    public List<SettingView> updateSettings(List<SettingUpdate> updates, String actor) {
        if (updates == null || updates.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No settings were provided.");
        }
        Map<String, RuntimeSetting> current = new LinkedHashMap<>(snapshotRows());
        int changed = 0;
        for (SettingUpdate update : updates) {
            String key = trim(update.key());
            String value = trim(update.value());
            SettingDefinition def = definitions.get(key);
            if (def == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown runtime setting: " + key);
            }
            String normalizedValue = normalizeValue(def, value);
            RuntimeSetting existing = current.get(key);
            String previous = existing == null ? def.defaultValue() : trim(existing.getSettingValue());
            if (normalizedValue.equals(previous)) {
                continue;
            }
            RuntimeSetting row = existing == null ? new RuntimeSetting() : existing;
            row.setSettingKey(key);
            row.setSettingValue(normalizedValue);
            row.setValueType(def.type().name().toLowerCase(Locale.ROOT));
            row.setDescription(def.description());
            row.setUpdatedBy(trim(actor));
            row.setUpdatedAt(Instant.now());
            runtimeSettingRepository.save(row);
            current.put(key, row);
            changed++;
            adminAuditService.log(
                actor,
                "runtime_setting.updated",
                key,
                "previous=" + previous + "; current=" + normalizedValue
            );
        }
        if (changed > 0) {
            invalidateCache();
        }
        return listSettings();
    }

    @Transactional(readOnly = true)
    public int intValue(String key) {
        SettingDefinition def = definitions.get(key);
        if (def == null || def.type() != SettingType.INT) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Invalid INT runtime setting key: " + key);
        }
        String raw = valueFor(def);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Runtime setting is invalid: " + key);
        }
    }

    @Transactional(readOnly = true)
    public boolean boolValue(String key) {
        SettingDefinition def = definitions.get(key);
        if (def == null || def.type() != SettingType.BOOLEAN) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Invalid BOOLEAN runtime setting key: " + key);
        }
        String raw = valueFor(def);
        if ("true".equalsIgnoreCase(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return false;
        }
        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Runtime setting is invalid: " + key);
    }

    private String valueFor(SettingDefinition def) {
        RuntimeSetting row = snapshotRows().get(def.key());
        if (row == null) {
            return def.defaultValue();
        }
        String raw = trim(row.getSettingValue());
        return raw.isBlank() ? def.defaultValue() : raw;
    }

    private String normalizeValue(SettingDefinition def, String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Value cannot be empty for: " + def.key());
        }
        return switch (def.type()) {
            case INT -> normalizeInt(def, raw);
            case BOOLEAN -> normalizeBoolean(def, raw);
            case STRING -> raw;
        };
    }

    private String normalizeInt(SettingDefinition def, String raw) {
        final int value;
        try {
            value = Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid number for: " + def.key());
        }
        if (def.minValue() != null && value < def.minValue()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, def.key() + " must be >= " + def.minValue());
        }
        if (def.maxValue() != null && value > def.maxValue()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, def.key() + " must be <= " + def.maxValue());
        }
        return String.valueOf(value);
    }

    private String normalizeBoolean(SettingDefinition def, String raw) {
        if ("true".equalsIgnoreCase(raw)) {
            return "true";
        }
        if ("false".equalsIgnoreCase(raw)) {
            return "false";
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid boolean for: " + def.key());
    }

    private Map<String, RuntimeSetting> snapshotRows() {
        long now = System.currentTimeMillis();
        if (now - cacheLoadedAtMs <= CACHE_TTL_MS && !cacheRows.isEmpty()) {
            return new LinkedHashMap<>(cacheRows);
        }
        synchronized (this) {
            long refreshNow = System.currentTimeMillis();
            if (refreshNow - cacheLoadedAtMs <= CACHE_TTL_MS && !cacheRows.isEmpty()) {
                return new LinkedHashMap<>(cacheRows);
            }
            cacheRows.clear();
            List<RuntimeSetting> rows = runtimeSettingRepository.findAll();
            for (RuntimeSetting row : rows) {
                if (row == null || row.getSettingKey() == null) {
                    continue;
                }
                if (!definitions.containsKey(row.getSettingKey())) {
                    continue;
                }
                cacheRows.put(row.getSettingKey(), row);
            }
            cacheLoadedAtMs = refreshNow;
            return new LinkedHashMap<>(cacheRows);
        }
    }

    private void invalidateCache() {
        cacheRows.clear();
        cacheLoadedAtMs = 0L;
    }

    private Map<String, SettingDefinition> buildDefinitions(AppProperties appProperties) {
        Map<String, SettingDefinition> map = new LinkedHashMap<>();
        map.put(KEY_DEFAULT_USER_TOKENS, new SettingDefinition(
            KEY_DEFAULT_USER_TOKENS,
            "Default free user tokens",
            "Token amount granted to a first-time user.",
            "tokens",
            SettingType.INT,
            String.valueOf(Math.max(0, appProperties.getDefaults().getUserTokens())),
            0,
            100_000,
            true,
            false
        ));
        map.put(KEY_TOKEN_COST_BALANCED, new SettingDefinition(
            KEY_TOKEN_COST_BALANCED,
            "Balanced mode token cost",
            "Token cost of a balanced quality process.",
            "tokens",
            SettingType.INT,
            String.valueOf(Math.max(0, appProperties.getDefaults().getTokenCostBalanced())),
            0,
            200,
            true,
            false
        ));
        map.put(KEY_TOKEN_COST_ULTRA, new SettingDefinition(
            KEY_TOKEN_COST_ULTRA,
            "Ultra mode token cost",
            "Token cost of an ultra quality process.",
            "tokens",
            SettingType.INT,
            String.valueOf(Math.max(0, appProperties.getDefaults().getTokenCostUltra())),
            0,
            400,
            true,
            false
        ));
        map.put(KEY_UPLOAD_MAX_IMAGE_MB, new SettingDefinition(
            KEY_UPLOAD_MAX_IMAGE_MB,
            "Max image upload size (MB)",
            "Maximum accepted image upload size.",
            "upload",
            SettingType.INT,
            String.valueOf(Math.max(1, appProperties.getUpload().getMaxImageMb())),
            1,
            500,
            true,
            false
        ));
        map.put(KEY_UPLOAD_MAX_VIDEO_MB, new SettingDefinition(
            KEY_UPLOAD_MAX_VIDEO_MB,
            "Max video upload size (MB)",
            "Maximum accepted video upload size.",
            "upload",
            SettingType.INT,
            String.valueOf(Math.max(1, appProperties.getUpload().getMaxVideoMb())),
            1,
            4096,
            true,
            false
        ));
        map.put(KEY_QUEUE_MAX_DEPTH, new SettingDefinition(
            KEY_QUEUE_MAX_DEPTH,
            "Queue max depth",
            "Maximum number of queued+processing jobs before rejecting new requests.",
            "queue",
            SettingType.INT,
            String.valueOf(Math.max(1, appProperties.getQueue().getMaxDepth())),
            1,
            100_000,
            true,
            false
        ));
        map.put(KEY_QUEUE_ETA_SECONDS_IMAGE, new SettingDefinition(
            KEY_QUEUE_ETA_SECONDS_IMAGE,
            "Image ETA unit seconds",
            "Fallback ETA unit for image jobs.",
            "queue",
            SettingType.INT,
            String.valueOf(Math.max(1, appProperties.getQueue().getEtaSecondsImage())),
            1,
            3600,
            true,
            false
        ));
        map.put(KEY_QUEUE_ETA_SECONDS_VIDEO, new SettingDefinition(
            KEY_QUEUE_ETA_SECONDS_VIDEO,
            "Video ETA unit seconds",
            "Fallback ETA unit for video jobs.",
            "queue",
            SettingType.INT,
            String.valueOf(Math.max(1, appProperties.getQueue().getEtaSecondsVideo())),
            1,
            7200,
            true,
            false
        ));
        map.put(KEY_QUEUE_ETA_MIN_SECONDS, new SettingDefinition(
            KEY_QUEUE_ETA_MIN_SECONDS,
            "ETA minimum seconds",
            "Lower bound of ETA values returned by status endpoint.",
            "queue",
            SettingType.INT,
            String.valueOf(Math.max(1, appProperties.getQueue().getEtaMinSeconds())),
            1,
            300,
            true,
            false
        ));
        map.put(KEY_STALE_JOB_REFUND_MINUTES, new SettingDefinition(
            KEY_STALE_JOB_REFUND_MINUTES,
            "Stale job refund minutes",
            "Recovery window used on startup for stale queued/processing jobs.",
            "recovery",
            SettingType.INT,
            String.valueOf(Math.max(1, appProperties.getDefaults().getStaleJobRefundMinutes())),
            1,
            1440,
            true,
            false
        ));
        return map;
    }

    private String trim(String value) {
        if (value == null) {
            return "";
        }
        return value.trim();
    }
}

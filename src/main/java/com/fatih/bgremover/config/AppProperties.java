package com.fatih.bgremover.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {
    private String jwtSecret;
    private int jwtExpiresMin;
    private String allowedOrigin;
    private String googleClientId;
    private boolean strictStartup;
    private Engine engine = new Engine();
    private Defaults defaults = new Defaults();
    private Storage storage = new Storage();
    private Privacy privacy = new Privacy();
    private Mail mail = new Mail();
    private Payment payment = new Payment();
    private Auth auth = new Auth();
    private RateLimit rateLimit = new RateLimit();
    private Upload upload = new Upload();

    public static class Engine {
        private String baseUrl;
        private String sharedToken;
        private int processTimeoutSec = 900;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getSharedToken() {
            return sharedToken;
        }

        public void setSharedToken(String sharedToken) {
            this.sharedToken = sharedToken;
        }

        public int getProcessTimeoutSec() {
            return processTimeoutSec;
        }

        public void setProcessTimeoutSec(int processTimeoutSec) {
            this.processTimeoutSec = processTimeoutSec;
        }
    }

    public static class Defaults {
        private int userTokens;
        private int tokenCostBalanced;
        private int tokenCostUltra;

        public int getUserTokens() {
            return userTokens;
        }

        public void setUserTokens(int userTokens) {
            this.userTokens = userTokens;
        }

        public int getTokenCostBalanced() {
            return tokenCostBalanced;
        }

        public void setTokenCostBalanced(int tokenCostBalanced) {
            this.tokenCostBalanced = tokenCostBalanced;
        }

        public int getTokenCostUltra() {
            return tokenCostUltra;
        }

        public void setTokenCostUltra(int tokenCostUltra) {
            this.tokenCostUltra = tokenCostUltra;
        }

    }

    public static class Storage {
        private boolean enabled;
        private String provider;
        private String bucket;
        private String region;
        private String endpoint;
        private String accessKey;
        private String secretKey;
        private boolean pathStyle;
        private boolean autoCreateBucket = true;
        private String publicBaseUrl;
        private boolean sseEnabled;
        private String sseMode = "AES256";
        private String sseKmsKeyId;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public String getBucket() {
            return bucket;
        }

        public void setBucket(String bucket) {
            this.bucket = bucket;
        }

        public String getRegion() {
            return region;
        }

        public void setRegion(String region) {
            this.region = region;
        }

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getAccessKey() {
            return accessKey;
        }

        public void setAccessKey(String accessKey) {
            this.accessKey = accessKey;
        }

        public String getSecretKey() {
            return secretKey;
        }

        public void setSecretKey(String secretKey) {
            this.secretKey = secretKey;
        }

        public boolean isPathStyle() {
            return pathStyle;
        }

        public void setPathStyle(boolean pathStyle) {
            this.pathStyle = pathStyle;
        }

        public boolean isAutoCreateBucket() {
            return autoCreateBucket;
        }

        public void setAutoCreateBucket(boolean autoCreateBucket) {
            this.autoCreateBucket = autoCreateBucket;
        }

        public String getPublicBaseUrl() {
            return publicBaseUrl;
        }

        public void setPublicBaseUrl(String publicBaseUrl) {
            this.publicBaseUrl = publicBaseUrl;
        }

        public boolean isSseEnabled() {
            return sseEnabled;
        }

        public void setSseEnabled(boolean sseEnabled) {
            this.sseEnabled = sseEnabled;
        }

        public String getSseMode() {
            return sseMode;
        }

        public void setSseMode(String sseMode) {
            this.sseMode = sseMode;
        }

        public String getSseKmsKeyId() {
            return sseKmsKeyId;
        }

        public void setSseKmsKeyId(String sseKmsKeyId) {
            this.sseKmsKeyId = sseKmsKeyId;
        }
    }

    public static class Privacy {
        private String deletionPepper;

        public String getDeletionPepper() {
            return deletionPepper;
        }

        public void setDeletionPepper(String deletionPepper) {
            this.deletionPepper = deletionPepper;
        }
    }

    public static class Mail {
        private String from;

        public String getFrom() {
            return from;
        }

        public void setFrom(String from) {
            this.from = from;
        }
    }

    public static class Payment {
        private String webhookSecret;
        private long webhookToleranceSec = 300;
        private String providerName;
        private String providerBaseUrl;
        private String providerApiKey;
        private String providerSecretKey;
        private int webhookLogRetentionDays = 45;
        private String webhookLogPruneCron = "0 15 * * * *";

        public String getWebhookSecret() {
            return webhookSecret;
        }

        public void setWebhookSecret(String webhookSecret) {
            this.webhookSecret = webhookSecret;
        }

        public long getWebhookToleranceSec() {
            return webhookToleranceSec;
        }

        public void setWebhookToleranceSec(long webhookToleranceSec) {
            this.webhookToleranceSec = webhookToleranceSec;
        }

        public String getProviderName() {
            return providerName;
        }

        public void setProviderName(String providerName) {
            this.providerName = providerName;
        }

        public String getProviderBaseUrl() {
            return providerBaseUrl;
        }

        public void setProviderBaseUrl(String providerBaseUrl) {
            this.providerBaseUrl = providerBaseUrl;
        }

        public String getProviderApiKey() {
            return providerApiKey;
        }

        public void setProviderApiKey(String providerApiKey) {
            this.providerApiKey = providerApiKey;
        }

        public String getProviderSecretKey() {
            return providerSecretKey;
        }

        public void setProviderSecretKey(String providerSecretKey) {
            this.providerSecretKey = providerSecretKey;
        }

        public int getWebhookLogRetentionDays() {
            return webhookLogRetentionDays;
        }

        public void setWebhookLogRetentionDays(int webhookLogRetentionDays) {
            this.webhookLogRetentionDays = webhookLogRetentionDays;
        }

        public String getWebhookLogPruneCron() {
            return webhookLogPruneCron;
        }

        public void setWebhookLogPruneCron(String webhookLogPruneCron) {
            this.webhookLogPruneCron = webhookLogPruneCron;
        }
    }

    public static class Auth {
        private boolean cookieSecure = true;
        private boolean cookieSecureAuto = true;
        private String cookieSameSite = "Lax";
        private String cookieDomain;

        public boolean isCookieSecure() {
            return cookieSecure;
        }

        public void setCookieSecure(boolean cookieSecure) {
            this.cookieSecure = cookieSecure;
        }

        public boolean isCookieSecureAuto() {
            return cookieSecureAuto;
        }

        public void setCookieSecureAuto(boolean cookieSecureAuto) {
            this.cookieSecureAuto = cookieSecureAuto;
        }

        public String getCookieSameSite() {
            return cookieSameSite;
        }

        public void setCookieSameSite(String cookieSameSite) {
            this.cookieSameSite = cookieSameSite;
        }

        public String getCookieDomain() {
            return cookieDomain;
        }

        public void setCookieDomain(String cookieDomain) {
            this.cookieDomain = cookieDomain;
        }
    }

    public static class RateLimit {
        private int authPerMinute = 24;
        private int processPerMinute = 16;
        private int frameExtractPerMinute = 36;
        private int webhookPerMinute = 120;

        public int getAuthPerMinute() {
            return authPerMinute;
        }

        public void setAuthPerMinute(int authPerMinute) {
            this.authPerMinute = authPerMinute;
        }

        public int getProcessPerMinute() {
            return processPerMinute;
        }

        public void setProcessPerMinute(int processPerMinute) {
            this.processPerMinute = processPerMinute;
        }

        public int getFrameExtractPerMinute() {
            return frameExtractPerMinute;
        }

        public void setFrameExtractPerMinute(int frameExtractPerMinute) {
            this.frameExtractPerMinute = frameExtractPerMinute;
        }

        public int getWebhookPerMinute() {
            return webhookPerMinute;
        }

        public void setWebhookPerMinute(int webhookPerMinute) {
            this.webhookPerMinute = webhookPerMinute;
        }
    }

    public static class Upload {
        private int maxImageMb = 15;
        private int maxVideoMb = 120;
        private int sniffBytes = 4096;
        private boolean strictMagic = true;

        public int getMaxImageMb() {
            return maxImageMb;
        }

        public void setMaxImageMb(int maxImageMb) {
            this.maxImageMb = maxImageMb;
        }

        public int getMaxVideoMb() {
            return maxVideoMb;
        }

        public void setMaxVideoMb(int maxVideoMb) {
            this.maxVideoMb = maxVideoMb;
        }

        public int getSniffBytes() {
            return sniffBytes;
        }

        public void setSniffBytes(int sniffBytes) {
            this.sniffBytes = sniffBytes;
        }

        public boolean isStrictMagic() {
            return strictMagic;
        }

        public void setStrictMagic(boolean strictMagic) {
            this.strictMagic = strictMagic;
        }
    }

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    public int getJwtExpiresMin() {
        return jwtExpiresMin;
    }

    public void setJwtExpiresMin(int jwtExpiresMin) {
        this.jwtExpiresMin = jwtExpiresMin;
    }

    public String getAllowedOrigin() {
        return allowedOrigin;
    }

    public void setAllowedOrigin(String allowedOrigin) {
        this.allowedOrigin = allowedOrigin;
    }

    public String getGoogleClientId() {
        return googleClientId;
    }

    public void setGoogleClientId(String googleClientId) {
        this.googleClientId = googleClientId;
    }

    public boolean isStrictStartup() {
        return strictStartup;
    }

    public void setStrictStartup(boolean strictStartup) {
        this.strictStartup = strictStartup;
    }

    public Engine getEngine() {
        return engine;
    }

    public void setEngine(Engine engine) {
        this.engine = engine;
    }

    public Defaults getDefaults() {
        return defaults;
    }

    public void setDefaults(Defaults defaults) {
        this.defaults = defaults;
    }

    public Storage getStorage() {
        return storage;
    }

    public void setStorage(Storage storage) {
        this.storage = storage;
    }

    public Privacy getPrivacy() {
        return privacy;
    }

    public void setPrivacy(Privacy privacy) {
        this.privacy = privacy;
    }

    public Mail getMail() {
        return mail;
    }

    public void setMail(Mail mail) {
        this.mail = mail;
    }

    public Payment getPayment() {
        return payment;
    }

    public void setPayment(Payment payment) {
        this.payment = payment;
    }

    public Auth getAuth() {
        return auth;
    }

    public void setAuth(Auth auth) {
        this.auth = auth;
    }

    public RateLimit getRateLimit() {
        return rateLimit;
    }

    public void setRateLimit(RateLimit rateLimit) {
        this.rateLimit = rateLimit;
    }

    public Upload getUpload() {
        return upload;
    }

    public void setUpload(Upload upload) {
        this.upload = upload;
    }
}

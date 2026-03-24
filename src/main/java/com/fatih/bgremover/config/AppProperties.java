package com.fatih.bgremover.config;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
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
    private Queue queue = new Queue();
    private Admin admin = new Admin();
    private AdminAuth adminAuth = new AdminAuth();

    public static class Engine {
        private String baseUrl;
        private String sharedToken;
        private int processTimeoutSec = 900;
        private boolean prewarmOnStartup;
        private String prewarmQuality = "ultra";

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

        public boolean isPrewarmOnStartup() {
            return prewarmOnStartup;
        }

        public void setPrewarmOnStartup(boolean prewarmOnStartup) {
            this.prewarmOnStartup = prewarmOnStartup;
        }

        public String getPrewarmQuality() {
            return prewarmQuality;
        }

        public void setPrewarmQuality(String prewarmQuality) {
            this.prewarmQuality = prewarmQuality;
        }
    }

    public static class Defaults {
        private int userTokens;
        private int tokenCostBalanced;
        private int tokenCostUltra;
        private int staleJobRefundMinutes = 30;
        private int maxInFlightProcessJobs = 64;
        private int inFlightAcquireTimeoutMs = 250;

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

        public int getStaleJobRefundMinutes() {
            return staleJobRefundMinutes;
        }

        public void setStaleJobRefundMinutes(int staleJobRefundMinutes) {
            this.staleJobRefundMinutes = staleJobRefundMinutes;
        }

        public int getMaxInFlightProcessJobs() {
            return maxInFlightProcessJobs;
        }

        public void setMaxInFlightProcessJobs(int maxInFlightProcessJobs) {
            this.maxInFlightProcessJobs = maxInFlightProcessJobs;
        }

        public int getInFlightAcquireTimeoutMs() {
            return inFlightAcquireTimeoutMs;
        }

        public void setInFlightAcquireTimeoutMs(int inFlightAcquireTimeoutMs) {
            this.inFlightAcquireTimeoutMs = inFlightAcquireTimeoutMs;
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
        private String piiKey;

        public String getDeletionPepper() {
            return deletionPepper;
        }

        public void setDeletionPepper(String deletionPepper) {
            this.deletionPepper = deletionPepper;
        }

        public String getPiiKey() {
            return piiKey;
        }

        public void setPiiKey(String piiKey) {
            this.piiKey = piiKey;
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
        public static class Plan {
            private String code;
            private String labelTr;
            private String labelEn;
            private int tokens;
            private BigDecimal amountTry = BigDecimal.ZERO;
            private int durationDays;
            private boolean watermarkFree;
            private boolean popular;

            public String getCode() {
                return code;
            }

            public void setCode(String code) {
                this.code = code;
            }

            public String getLabelTr() {
                return labelTr;
            }

            public void setLabelTr(String labelTr) {
                this.labelTr = labelTr;
            }

            public String getLabelEn() {
                return labelEn;
            }

            public void setLabelEn(String labelEn) {
                this.labelEn = labelEn;
            }

            public int getTokens() {
                return tokens;
            }

            public void setTokens(int tokens) {
                this.tokens = tokens;
            }

            public BigDecimal getAmountTry() {
                return amountTry;
            }

            public void setAmountTry(BigDecimal amountTry) {
                this.amountTry = amountTry;
            }

            public int getDurationDays() {
                return durationDays;
            }

            public void setDurationDays(int durationDays) {
                this.durationDays = durationDays;
            }

            public boolean isWatermarkFree() {
                return watermarkFree;
            }

            public void setWatermarkFree(boolean watermarkFree) {
                this.watermarkFree = watermarkFree;
            }

            public boolean isPopular() {
                return popular;
            }

            public void setPopular(boolean popular) {
                this.popular = popular;
            }
        }

        private String webhookSecret;
        private long webhookToleranceSec = 300;
        private String providerName;
        private String providerBaseUrl;
        private String providerApiKey;
        private String providerSecretKey;
        private int webhookLogRetentionDays = 45;
        private String webhookLogPruneCron = "0 15 * * * *";
        private Plan starterMonthly = new Plan();
        private Plan proMonthly = new Plan();
        private Plan proYearly = new Plan();

        public Payment() {
            starterMonthly.setCode("starter_monthly");
            starterMonthly.setLabelTr("Başlangıç Aylık");
            starterMonthly.setLabelEn("Starter Monthly");
            starterMonthly.setTokens(120);
            starterMonthly.setAmountTry(new BigDecimal("149.00"));
            starterMonthly.setDurationDays(31);
            starterMonthly.setWatermarkFree(false);
            starterMonthly.setPopular(false);

            proMonthly.setCode("pro_monthly");
            proMonthly.setLabelTr("Pro Aylık");
            proMonthly.setLabelEn("Pro Monthly");
            proMonthly.setTokens(380);
            proMonthly.setAmountTry(new BigDecimal("349.00"));
            proMonthly.setDurationDays(31);
            proMonthly.setWatermarkFree(true);
            proMonthly.setPopular(true);

            proYearly.setCode("pro_yearly");
            proYearly.setLabelTr("Pro Yıllık");
            proYearly.setLabelEn("Pro Yearly");
            proYearly.setTokens(5000);
            proYearly.setAmountTry(new BigDecimal("2990.00"));
            proYearly.setDurationDays(365);
            proYearly.setWatermarkFree(true);
            proYearly.setPopular(false);
        }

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

        public Plan getStarterMonthly() {
            return starterMonthly;
        }

        public void setStarterMonthly(Plan starterMonthly) {
            this.starterMonthly = starterMonthly;
        }

        public Plan getProMonthly() {
            return proMonthly;
        }

        public void setProMonthly(Plan proMonthly) {
            this.proMonthly = proMonthly;
        }

        public Plan getProYearly() {
            return proYearly;
        }

        public void setProYearly(Plan proYearly) {
            this.proYearly = proYearly;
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
        private int statusPerMinute = 120;
        private int frameExtractPerMinute = 36;
        private int webhookPerMinute = 120;
        private boolean trustForwardedFor = false;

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

        public int getStatusPerMinute() {
            return statusPerMinute;
        }

        public void setStatusPerMinute(int statusPerMinute) {
            this.statusPerMinute = statusPerMinute;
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

        public boolean isTrustForwardedFor() {
            return trustForwardedFor;
        }

        public void setTrustForwardedFor(boolean trustForwardedFor) {
            this.trustForwardedFor = trustForwardedFor;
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

    public static class Queue {
        private boolean enabled = true;
        private String name = "media.jobs.queue";
        private String exchange = "media.jobs.exchange";
        private String routingKey = "media.jobs.submit";
        private int prefetch = 1;
        private int consumers = 2;
        private int maxDepth = 500;
        private int etaSecondsImage = 12;
        private int etaSecondsVideo = 45;
        private int etaSampleSize = 30;
        private int etaMinSeconds = 2;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getExchange() {
            return exchange;
        }

        public void setExchange(String exchange) {
            this.exchange = exchange;
        }

        public String getRoutingKey() {
            return routingKey;
        }

        public void setRoutingKey(String routingKey) {
            this.routingKey = routingKey;
        }

        public int getPrefetch() {
            return prefetch;
        }

        public void setPrefetch(int prefetch) {
            this.prefetch = prefetch;
        }

        public int getConsumers() {
            return consumers;
        }

        public void setConsumers(int consumers) {
            this.consumers = consumers;
        }

        public int getMaxDepth() {
            return maxDepth;
        }

        public void setMaxDepth(int maxDepth) {
            this.maxDepth = maxDepth;
        }

        public int getEtaSecondsImage() {
            return etaSecondsImage;
        }

        public void setEtaSecondsImage(int etaSecondsImage) {
            this.etaSecondsImage = etaSecondsImage;
        }

        public int getEtaSecondsVideo() {
            return etaSecondsVideo;
        }

        public void setEtaSecondsVideo(int etaSecondsVideo) {
            this.etaSecondsVideo = etaSecondsVideo;
        }

        public int getEtaSampleSize() {
            return etaSampleSize;
        }

        public void setEtaSampleSize(int etaSampleSize) {
            this.etaSampleSize = etaSampleSize;
        }

        public int getEtaMinSeconds() {
            return etaMinSeconds;
        }

        public void setEtaMinSeconds(int etaMinSeconds) {
            this.etaMinSeconds = etaMinSeconds;
        }
    }

    public static class Admin {
        private boolean enabled = false;
        private List<String> allowedEmails = new ArrayList<>();
        private String accessKey;
        private boolean requireAccessKey = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public List<String> getAllowedEmails() {
            return allowedEmails;
        }

        public void setAllowedEmails(List<String> allowedEmails) {
            this.allowedEmails = allowedEmails;
        }

        public String getAccessKey() {
            return accessKey;
        }

        public void setAccessKey(String accessKey) {
            this.accessKey = accessKey;
        }

        public boolean isRequireAccessKey() {
            return requireAccessKey;
        }

        public void setRequireAccessKey(boolean requireAccessKey) {
            this.requireAccessKey = requireAccessKey;
        }
    }

    public static class AdminAuth {
        private boolean enabled = false;
        private String username;
        private String email;
        private String passwordHash;
        private String bootstrapPassword;
        private int sessionTtlMin = 180;
        private int resetCodeTtlMin = 10;
        private int resetCooldownSec = 60;
        private int resetMaxAttempts = 8;
        private int maxFailedLogins = 5;
        private int lockMinutes = 15;
        private String cookieName = "backdroply_admin";
        private String cookieSameSite = "Strict";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getEmail() {
            return email;
        }

        public void setEmail(String email) {
            this.email = email;
        }

        public String getPasswordHash() {
            return passwordHash;
        }

        public void setPasswordHash(String passwordHash) {
            this.passwordHash = passwordHash;
        }

        public String getBootstrapPassword() {
            return bootstrapPassword;
        }

        public void setBootstrapPassword(String bootstrapPassword) {
            this.bootstrapPassword = bootstrapPassword;
        }

        public int getSessionTtlMin() {
            return sessionTtlMin;
        }

        public void setSessionTtlMin(int sessionTtlMin) {
            this.sessionTtlMin = sessionTtlMin;
        }

        public int getResetCodeTtlMin() {
            return resetCodeTtlMin;
        }

        public void setResetCodeTtlMin(int resetCodeTtlMin) {
            this.resetCodeTtlMin = resetCodeTtlMin;
        }

        public int getResetCooldownSec() {
            return resetCooldownSec;
        }

        public void setResetCooldownSec(int resetCooldownSec) {
            this.resetCooldownSec = resetCooldownSec;
        }

        public int getResetMaxAttempts() {
            return resetMaxAttempts;
        }

        public void setResetMaxAttempts(int resetMaxAttempts) {
            this.resetMaxAttempts = resetMaxAttempts;
        }

        public int getMaxFailedLogins() {
            return maxFailedLogins;
        }

        public void setMaxFailedLogins(int maxFailedLogins) {
            this.maxFailedLogins = maxFailedLogins;
        }

        public int getLockMinutes() {
            return lockMinutes;
        }

        public void setLockMinutes(int lockMinutes) {
            this.lockMinutes = lockMinutes;
        }

        public String getCookieName() {
            return cookieName;
        }

        public void setCookieName(String cookieName) {
            this.cookieName = cookieName;
        }

        public String getCookieSameSite() {
            return cookieSameSite;
        }

        public void setCookieSameSite(String cookieSameSite) {
            this.cookieSameSite = cookieSameSite;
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

    public Queue getQueue() {
        return queue;
    }

    public void setQueue(Queue queue) {
        this.queue = queue;
    }

    public Admin getAdmin() {
        return admin;
    }

    public void setAdmin(Admin admin) {
        this.admin = admin;
    }

    public AdminAuth getAdminAuth() {
        return adminAuth;
    }

    public void setAdminAuth(AdminAuth adminAuth) {
        this.adminAuth = adminAuth;
    }
}

package com.banking.clearing.common.config;

import com.banking.clearing.common.error.ConfigurationException;
import com.banking.clearing.common.money.Money;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * 应用配置：机构目录、清算账户与演示场景数据统一从 properties 读取。
 *
 * <p>加载优先级：</p>
 * <ol>
 *   <li>系统属性 {@code -Dclearing.config=<文件路径>}；</li>
 *   <li>classpath 根目录下的 {@value #DEFAULT_RESOURCE}（由 platform-common 提供）。</li>
 * </ol>
 *
 * <p>文件按 UTF-8 解析，支持中文机构名称；缺失或格式非法时抛出
 * {@link ConfigurationException}，并带上键名与配置来源，便于定位。</p>
 */
public final class ClearingConfig {

    public static final String DEFAULT_RESOURCE = "clearing.properties";
    public static final String LOCATION_PROPERTY = "clearing.config";

    private final Properties properties;
    private final String source;

    private ClearingConfig(Properties properties, String source) {
        this.properties = properties;
        this.source = source;
    }

    /** 按“外部文件优先、classpath 默认值兜底”的顺序加载配置。 */
    public static ClearingConfig load() {
        String external = System.getProperty(LOCATION_PROPERTY);
        if (external != null && !external.isBlank()) {
            return fromPath(Path.of(external.trim()));
        }
        return fromClasspath(DEFAULT_RESOURCE);
    }

    public static ClearingConfig fromClasspath(String resource) {
        InputStream stream = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream(resource);
        if (stream == null) {
            stream = ClearingConfig.class.getClassLoader().getResourceAsStream(resource);
        }
        if (stream == null) {
            throw new ConfigurationException("config resource not found on classpath: " + resource);
        }
        return read(stream, "classpath:" + resource);
    }

    public static ClearingConfig fromPath(Path path) {
        if (!Files.isRegularFile(path)) {
            throw new ConfigurationException("config file not found: " + path.toAbsolutePath());
        }
        try (InputStream stream = Files.newInputStream(path)) {
            return read(stream, path.toAbsolutePath().toString());
        } catch (IOException exception) {
            throw new ConfigurationException("failed to read config file: " + path, exception);
        }
    }

    private static ClearingConfig read(InputStream stream, String source) {
        Properties properties = new Properties();
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException exception) {
            throw new ConfigurationException("failed to parse config: " + source, exception);
        }
        return new ClearingConfig(properties, source);
    }

    /** 配置来源，用于错误信息与启动日志。 */
    public String source() {
        return source;
    }

    public Optional<String> find(String key) {
        String override = System.getProperty(key);
        if (override != null && !override.isBlank()) {
            return Optional.of(override.trim());
        }
        String value = properties.getProperty(key);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.trim());
    }

    public String require(String key) {
        return find(key).orElseThrow(() -> new ConfigurationException(
                "missing config key '" + key + "' in " + source));
    }

    public String get(String key, String fallback) {
        return find(key).orElse(fallback);
    }

    public int integer(String key) {
        String raw = require(key);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException exception) {
            throw new ConfigurationException(
                    "config key '" + key + "' must be an integer but was '" + raw + "' in " + source,
                    exception);
        }
    }

    public boolean flag(String key, boolean fallback) {
        return find(key).map(Boolean::parseBoolean).orElse(fallback);
    }

    public Money money(String key) {
        String raw = require(key);
        try {
            return Money.of(raw);
        } catch (RuntimeException exception) {
            throw new ConfigurationException(
                    "config key '" + key + "' is not a valid amount: '" + raw + "' in " + source,
                    exception);
        }
    }

    /** 逗号分隔的列表，保留配置中的顺序，元素去空格且忽略空项。 */
    public List<String> list(String key) {
        String raw = require(key);
        List<String> values = new ArrayList<>();
        for (String part : raw.split(",")) {
            String value = part.trim();
            if (!value.isEmpty()) {
                values.add(value);
            }
        }
        if (values.isEmpty()) {
            throw new ConfigurationException(
                    "config key '" + key + "' must contain at least one value in " + source);
        }
        return List.copyOf(values);
    }
}
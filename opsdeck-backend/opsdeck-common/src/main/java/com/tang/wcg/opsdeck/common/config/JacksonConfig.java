package com.tang.wcg.opsdeck.common.config;

import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.TimeZone;

/**
 * 接口时间统一为 yyyy-MM-dd HH:mm:ss（技术设计 8.1）。
 * 实体使用 LocalDateTime，必须单独配置序列化器，spring.jackson.date-format 对 java.time 类型不生效。
 */
@Configuration
public class JacksonConfig {

    public static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer dateTimeCustomizer() {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(DATE_TIME_PATTERN);
        return builder -> builder
                .serializers(new LocalDateTimeSerializer(formatter))
                .deserializers(new LocalDateTimeDeserializer(formatter))
                .timeZone(TimeZone.getTimeZone("Asia/Shanghai"));
    }

    /**
     * 主键与各类外键统一按字符串输出。
     * <p>
     * 雪花 ID 是 19 位，超出 JavaScript 的 Number.MAX_SAFE_INTEGER，直接给数字会被前端四舍五入，
     * 之后按 ID 调接口就会变成「实例不存在」。这里对名字为 id 或以 Id 结尾的 Long 字段统一转字符串，
     * 不逐个字段加注解，新增 VO 也不会漏。
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer idToStringCustomizer() {
        return builder -> builder.postConfigurer(mapper -> {
            SimpleModule module = new SimpleModule("opsdeck-id-to-string");
            module.setSerializerModifier(new BeanSerializerModifier() {
                @Override
                public List<BeanPropertyWriter> changeProperties(SerializationConfig config,
                                                                 BeanDescription beanDesc,
                                                                 List<BeanPropertyWriter> writers) {
                    for (BeanPropertyWriter writer : writers) {
                        Class<?> raw = writer.getType().getRawClass();
                        if (raw != Long.class && raw != long.class) {
                            continue;
                        }
                        // 已经有序列化器的（例如 BaseEntity.id 上的 @JsonSerialize）不再覆盖，
                        // Jackson 不允许重复 assign，硬改会抛「Cannot override _serializer」
                        if (writer.getSerializer() != null) {
                            continue;
                        }
                        String name = writer.getName();
                        if ("id".equals(name) || name.endsWith("Id")) {
                            writer.assignSerializer(ToStringSerializer.instance);
                        }
                    }
                    return writers;
                }
            });
            mapper.registerModule(module);
        });
    }
}

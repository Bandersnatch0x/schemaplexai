package com.schemaplexai.model.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Registers {@link BaseEntityMetaObjectHandler} for every service that depends
 * on {@code schemaplexai-model}, regardless of its {@code @ComponentScan}
 * packages. Registered via
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}.
 */
@AutoConfiguration
public class BaseEntityFillAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(MetaObjectHandler.class)
    public MetaObjectHandler baseEntityMetaObjectHandler() {
        return new BaseEntityMetaObjectHandler();
    }
}

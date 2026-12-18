package com.schemaplexai.model.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class BaseEntityFillAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(BaseEntityFillAutoConfiguration.class));

    @Test
    void registersBaseEntityMetaObjectHandlerBean() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(MetaObjectHandler.class);
            assertThat(context.getBean(MetaObjectHandler.class))
                    .isInstanceOf(BaseEntityMetaObjectHandler.class);
        });
    }

    @Test
    void backsOffWhenMetaObjectHandlerBeanAlreadyExists() {
        MetaObjectHandler existing = new BaseEntityMetaObjectHandler();

        contextRunner
                .withBean(MetaObjectHandler.class, () -> existing)
                .run(context -> {
                    assertThat(context).hasSingleBean(MetaObjectHandler.class);
                    assertThat(context.getBean(MetaObjectHandler.class)).isSameAs(existing);
                });
    }
}

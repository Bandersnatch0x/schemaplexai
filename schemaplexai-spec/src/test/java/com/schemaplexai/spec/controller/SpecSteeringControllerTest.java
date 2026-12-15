package com.schemaplexai.spec.controller;

import com.schemaplexai.common.page.PageParam;
import com.schemaplexai.common.result.Result;
import com.schemaplexai.model.dto.PageResult;
import com.schemaplexai.spec.entity.SfSpecSteering;
import com.schemaplexai.spec.service.SpecSteeringService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SpecSteeringControllerTest {

    @Mock
    private SpecSteeringService specSteeringService;

    @InjectMocks
    private SpecSteeringController specSteeringController;

    private SfSpecSteering steering;

    @BeforeEach
    void setUp() {
        steering = new SfSpecSteering();
        steering.setId(1L);
        steering.setSpecId(1L);
        steering.setDirection("enhance");
        steering.setConstraints("max 1000 words");
        steering.setAcceptanceCriteria("clear and concise");
    }

    // ========== CRUD ==========

    @Test
    void create_returnsId() {
        // The server clears the body id and the id generator assigns a new one.
        when(specSteeringService.save(any())).thenAnswer(invocation -> {
            SfSpecSteering saved = invocation.getArgument(0);
            saved.setId(1L);
            return true;
        });

        Result<Long> result = specSteeringController.create(steering);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isEqualTo(1L);
    }

    @Test
    void update_returnsBoolean() {
        when(specSteeringService.updateById(any())).thenReturn(true);

        Result<Boolean> result = specSteeringController.update(1L, steering);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isTrue();
    }

    @Test
    void create_clearsServerControlledFieldsFromBody() {
        SfSpecSteering body = new SfSpecSteering();
        body.setId(99L);
        body.setTenantId("999");
        body.setDeleted(1);
        body.setCreatedBy(7L);
        body.setUpdatedBy(8L);
        body.setDirection("enhance");
        when(specSteeringService.save(any())).thenReturn(true);

        specSteeringController.create(body);

        ArgumentCaptor<SfSpecSteering> captor = ArgumentCaptor.forClass(SfSpecSteering.class);
        verify(specSteeringService).save(captor.capture());
        SfSpecSteering saved = captor.getValue();
        assertThat(saved.getId()).isNull();
        assertThat(saved.getTenantId()).isNull();
        assertThat(saved.getDeleted()).isNull();
        assertThat(saved.getCreatedBy()).isNull();
        assertThat(saved.getUpdatedBy()).isNull();
        assertThat(saved.getDirection()).isEqualTo("enhance");
    }

    @Test
    void update_clearsServerControlledFieldsButKeepsPathId() {
        SfSpecSteering body = new SfSpecSteering();
        body.setTenantId("999");
        body.setDeleted(1);
        body.setCreatedBy(7L);
        body.setUpdatedBy(8L);
        body.setDirection("enhance");
        when(specSteeringService.updateById(any())).thenReturn(true);

        specSteeringController.update(5L, body);

        ArgumentCaptor<SfSpecSteering> captor = ArgumentCaptor.forClass(SfSpecSteering.class);
        verify(specSteeringService).updateById(captor.capture());
        SfSpecSteering updated = captor.getValue();
        assertThat(updated.getId()).isEqualTo(5L);
        assertThat(updated.getTenantId()).isNull();
        assertThat(updated.getDeleted()).isNull();
        assertThat(updated.getCreatedBy()).isNull();
        assertThat(updated.getUpdatedBy()).isNull();
    }

    @Test
    void delete_returnsBoolean() {
        when(specSteeringService.removeById(1L)).thenReturn(true);

        Result<Boolean> result = specSteeringController.delete(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isTrue();
    }

    @Test
    void get_found() {
        when(specSteeringService.getById(1L)).thenReturn(steering);

        Result<SfSpecSteering> result = specSteeringController.get(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().getDirection()).isEqualTo("enhance");
    }

    @Test
    void get_notFound() {
        when(specSteeringService.getById(1L)).thenReturn(null);

        Result<SfSpecSteering> result = specSteeringController.get(1L);

        assertThat(result.getCode()).isEqualTo(404);
    }

    @Test
    void page_returnsPageResult() {
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<SfSpecSteering> mpPage =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 10, 1);
        mpPage.setRecords(List.of(steering));
        when(specSteeringService.page(any())).thenReturn(mpPage);

        PageParam pageParam = new PageParam();
        pageParam.setCurrent(1L);
        pageParam.setSize(10L);

        Result<PageResult<SfSpecSteering>> result = specSteeringController.page(pageParam);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().getRecords()).hasSize(1);
        assertThat(result.getData().getTotal()).isEqualTo(1L);
    }

    // ========== Custom endpoints ==========

    @Test
    void evaluateSteeringRules_returnsMap() {
        Map<String, Boolean> evaluation = Map.of("length", true, "clarity", false);
        when(specSteeringService.evaluateSteeringRules(1L, "test content")).thenReturn(evaluation);

        Result<Map<String, Boolean>> result = specSteeringController.evaluateSteeringRules(1L, "test content");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).hasSize(2);
        assertThat(result.getData().get("length")).isTrue();
    }

    @Test
    void applySteering_returnsString() {
        when(specSteeringService.applySteering(1L, "original")).thenReturn("guided");

        Result<String> result = specSteeringController.applySteering(1L, "original");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isEqualTo("guided");
    }

    @Test
    void listActiveSteerings_returnsList() {
        when(specSteeringService.listActiveSteerings(1L)).thenReturn(List.of(steering));

        Result<List<SfSpecSteering>> result = specSteeringController.listActiveSteerings(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).hasSize(1);
    }

    @Test
    void validateSteeringConfig_returnsTrue() {
        when(specSteeringService.validateSteeringConfig(1L)).thenReturn(true);

        Result<Boolean> result = specSteeringController.validateSteeringConfig(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isTrue();
    }

    @Test
    void validateSteeringConfig_returnsFalse() {
        when(specSteeringService.validateSteeringConfig(1L)).thenReturn(false);

        Result<Boolean> result = specSteeringController.validateSteeringConfig(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isFalse();
    }

    @Test
    void buildPromptFragment_returnsFragment() {
        when(specSteeringService.buildPromptFragment(1L)).thenReturn("## Steering Constraints\n");

        Result<String> result = specSteeringController.buildPromptFragment(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).contains("Steering Constraints");
    }
}

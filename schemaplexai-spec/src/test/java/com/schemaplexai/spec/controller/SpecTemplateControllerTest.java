package com.schemaplexai.spec.controller;

import com.schemaplexai.common.page.PageParam;
import com.schemaplexai.common.result.Result;
import com.schemaplexai.model.dto.PageResult;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecTemplate;
import com.schemaplexai.spec.service.SpecTemplateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SpecTemplateControllerTest {

    @Mock
    private SpecTemplateService specTemplateService;

    @InjectMocks
    private SpecTemplateController specTemplateController;

    private SfSpecTemplate template;
    private SfSpec spec;

    @BeforeEach
    void setUp() {
        template = new SfSpecTemplate();
        template.setId(1L);
        template.setName("Default PRD");
        template.setContent("template content");
        template.setCategory("PRD");

        spec = new SfSpec();
        spec.setId(1L);
        spec.setTitle("New Spec");
        spec.setType("PRD");
    }

    // ========== CRUD ==========

    @Test
    void create_returnsId() {
        // The server clears the body id and the id generator assigns a new one.
        when(specTemplateService.save(any())).thenAnswer(invocation -> {
            SfSpecTemplate saved = invocation.getArgument(0);
            saved.setId(1L);
            return true;
        });

        Result<Long> result = specTemplateController.create(template);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isEqualTo(1L);
    }

    @Test
    void update_returnsBoolean() {
        when(specTemplateService.updateById(any())).thenReturn(true);

        Result<Boolean> result = specTemplateController.update(1L, template);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isTrue();
    }

    @Test
    void create_clearsServerControlledFieldsFromBody() {
        SfSpecTemplate body = new SfSpecTemplate();
        body.setId(99L);
        body.setTenantId("999");
        body.setDeleted(1);
        body.setCreatedBy(7L);
        body.setUpdatedBy(8L);
        body.setName("tpl");
        when(specTemplateService.save(any())).thenReturn(true);

        specTemplateController.create(body);

        ArgumentCaptor<SfSpecTemplate> captor = ArgumentCaptor.forClass(SfSpecTemplate.class);
        verify(specTemplateService).save(captor.capture());
        SfSpecTemplate saved = captor.getValue();
        assertThat(saved.getId()).isNull();
        assertThat(saved.getTenantId()).isNull();
        assertThat(saved.getDeleted()).isNull();
        assertThat(saved.getCreatedBy()).isNull();
        assertThat(saved.getUpdatedBy()).isNull();
        assertThat(saved.getName()).isEqualTo("tpl");
    }

    @Test
    void update_clearsServerControlledFieldsButKeepsPathId() {
        SfSpecTemplate body = new SfSpecTemplate();
        body.setTenantId("999");
        body.setDeleted(1);
        body.setCreatedBy(7L);
        body.setUpdatedBy(8L);
        body.setName("tpl");
        when(specTemplateService.updateById(any())).thenReturn(true);

        specTemplateController.update(5L, body);

        ArgumentCaptor<SfSpecTemplate> captor = ArgumentCaptor.forClass(SfSpecTemplate.class);
        verify(specTemplateService).updateById(captor.capture());
        SfSpecTemplate updated = captor.getValue();
        assertThat(updated.getId()).isEqualTo(5L);
        assertThat(updated.getTenantId()).isNull();
        assertThat(updated.getDeleted()).isNull();
        assertThat(updated.getCreatedBy()).isNull();
        assertThat(updated.getUpdatedBy()).isNull();
    }

    @Test
    void delete_returnsBoolean() {
        when(specTemplateService.removeById(1L)).thenReturn(true);

        Result<Boolean> result = specTemplateController.delete(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).isTrue();
    }

    @Test
    void get_found() {
        when(specTemplateService.getById(1L)).thenReturn(template);

        Result<SfSpecTemplate> result = specTemplateController.get(1L);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().getName()).isEqualTo("Default PRD");
    }

    @Test
    void get_notFound() {
        when(specTemplateService.getById(1L)).thenReturn(null);

        Result<SfSpecTemplate> result = specTemplateController.get(1L);

        assertThat(result.getCode()).isEqualTo(404);
    }

    @Test
    void page_returnsPageResult() {
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<SfSpecTemplate> mpPage =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 10, 1);
        mpPage.setRecords(List.of(template));
        when(specTemplateService.page(any())).thenReturn(mpPage);

        PageParam pageParam = new PageParam();
        pageParam.setCurrent(1L);
        pageParam.setSize(10L);

        Result<PageResult<SfSpecTemplate>> result = specTemplateController.page(pageParam);

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().getRecords()).hasSize(1);
        assertThat(result.getData().getTotal()).isEqualTo(1L);
    }

    // ========== Custom endpoints ==========

    @Test
    void applyTemplate_returnsSpec() {
        when(specTemplateService.applyTemplate(1L, null, "New Spec", "PRD")).thenReturn(spec);

        Result<SfSpec> result = specTemplateController.applyTemplate(1L, null, "New Spec", "PRD");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().getTitle()).isEqualTo("New Spec");
    }

    @Test
    void applyTemplate_withSpecId_returnsSpec() {
        when(specTemplateService.applyTemplate(1L, 2L, "Updated Spec", "PRD")).thenReturn(spec);

        Result<SfSpec> result = specTemplateController.applyTemplate(1L, 2L, "Updated Spec", "PRD");

        assertThat(result.getCode()).isEqualTo(200);
    }

    @Test
    void getDefaultTemplate_found() {
        when(specTemplateService.getDefaultTemplate("PRD")).thenReturn(Optional.of(template));

        Result<SfSpecTemplate> result = specTemplateController.getDefaultTemplate("PRD");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().getCategory()).isEqualTo("PRD");
    }

    @Test
    void getDefaultTemplate_notFound() {
        when(specTemplateService.getDefaultTemplate("PRD")).thenReturn(Optional.empty());

        Result<SfSpecTemplate> result = specTemplateController.getDefaultTemplate("PRD");

        assertThat(result.getCode()).isEqualTo(404);
    }

    @Test
    void listTemplatesByCategory_returnsList() {
        when(specTemplateService.listTemplatesByCategory("PRD")).thenReturn(List.of(template));

        Result<List<SfSpecTemplate>> result = specTemplateController.listTemplatesByCategory("PRD");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData()).hasSize(1);
    }

    @Test
    void cloneTemplate_returnsTemplate() {
        SfSpecTemplate cloned = new SfSpecTemplate();
        cloned.setId(2L);
        cloned.setName("Cloned Template");

        when(specTemplateService.cloneTemplate(1L, "Cloned Template")).thenReturn(cloned);

        Result<SfSpecTemplate> result = specTemplateController.cloneTemplate(1L, "Cloned Template");

        assertThat(result.getCode()).isEqualTo(200);
        assertThat(result.getData().getName()).isEqualTo("Cloned Template");
    }
}

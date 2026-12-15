package com.schemaplexai.spec.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.schemaplexai.common.context.TenantContextHolder;
import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.domain.SpecStatus;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecTemplate;
import com.schemaplexai.spec.mapper.SfSpecMapper;
import com.schemaplexai.spec.mapper.SfSpecTemplateMapper;
import com.schemaplexai.spec.service.SpecChangeTracker;
import com.schemaplexai.spec.service.SpecTemplateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Transactional(rollbackFor = Exception.class)
@Service
@RequiredArgsConstructor
public class SpecTemplateServiceImpl extends ServiceImpl<SfSpecTemplateMapper, SfSpecTemplate> implements SpecTemplateService {

    private final SfSpecTemplateMapper specTemplateMapper;
    private final SfSpecMapper specMapper;
    private final SpecChangeTracker changeTracker;

    @Override
    public SfSpec applyTemplate(Long templateId, Long specId, String title, String type) {
        validateTemplateId(templateId);
        if (specId == null) {
            validateSpecTitle(title);
            validateSpecType(type);
        }
        SfSpecTemplate template = specTemplateMapper.selectById(templateId);
        if (template == null) {
            throw new BaseException(ResultCode.NOT_FOUND, "Template not found");
        }

        SfSpec spec;
        if (specId != null) {
            spec = specMapper.selectById(specId);
            if (spec == null) {
                throw new BaseException(ResultCode.SPEC_NOT_FOUND);
            }
            // Overwriting content is an edit: only drafts are editable (§3.1).
            if (!SpecStatus.isEditable(spec.getStatus())) {
                throw new BaseException(ResultCode.FORBIDDEN,
                        "Spec " + specId + " is not editable in status " + spec.getStatus());
            }
            SfSpec before = SpecChangeTracker.snapshot(spec);
            spec.setContent(template.getContent());
            spec.setUpdatedAt(LocalDateTime.now());
            int rows = specMapper.updateById(spec);
            if (rows == 0) {
                // @Version guard matched nothing: a concurrent writer won.
                // Returning the in-memory spec would silently drop the write.
                throw new BaseException(ResultCode.CONFLICT,
                        "Spec " + specId + " was modified concurrently; reload and retry");
            }
            changeTracker.recordUpdate(before, spec, null);
            log.info("Applied template {} to spec {}", templateId, specId);
        } else {
            spec = new SfSpec();
            spec.setTitle(title);
            spec.setType(type);
            spec.setStatus(SpecStatus.DRAFT);
            spec.setContent(template.getContent());
            specMapper.insert(spec);
            changeTracker.recordCreation(spec);
            log.info("Created spec {} from template {}", spec.getId(), templateId);
        }
        return spec;
    }

    @Override
    public Optional<SfSpecTemplate> getDefaultTemplate(String category) {
        String tenantId = TenantContextHolder.getTenantId();
        LambdaQueryWrapper<SfSpecTemplate> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SfSpecTemplate::getCategory, category);
        if (tenantId != null) {
            wrapper.eq(SfSpecTemplate::getTenantId, tenantId);
        }
        wrapper.orderByAsc(SfSpecTemplate::getCreatedAt);
        SfSpecTemplate template = specTemplateMapper.selectOne(wrapper);
        return Optional.ofNullable(template);
    }

    @Override
    public List<SfSpecTemplate> listTemplatesByCategory(String category) {
        String tenantId = TenantContextHolder.getTenantId();
        LambdaQueryWrapper<SfSpecTemplate> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SfSpecTemplate::getCategory, category);
        if (tenantId != null) {
            wrapper.eq(SfSpecTemplate::getTenantId, tenantId);
        }
        wrapper.orderByAsc(SfSpecTemplate::getName);
        return specTemplateMapper.selectList(wrapper);
    }

    @Override
    public SfSpecTemplate cloneTemplate(Long templateId, String newName) {
        validateTemplateId(templateId);
        if (newName == null || newName.isBlank()) {
            throw new BaseException(ResultCode.PARAM_ERROR, "newName is required");
        }
        SfSpecTemplate source = specTemplateMapper.selectById(templateId);
        if (source == null) {
            throw new BaseException(ResultCode.NOT_FOUND, "Template not found");
        }

        SfSpecTemplate clone = new SfSpecTemplate();
        clone.setName(newName);
        clone.setContent(source.getContent());
        clone.setCategory(source.getCategory());
        specTemplateMapper.insert(clone);

        log.info("Cloned template {} to new template {}", templateId, clone.getId());
        return clone;
    }

    private void validateTemplateId(Long templateId) {
        if (templateId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "templateId is required");
        }
    }

    private void validateSpecTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new BaseException(ResultCode.PARAM_ERROR, "title is required");
        }
    }

    private void validateSpecType(String type) {
        if (type == null || type.isBlank()) {
            throw new BaseException(ResultCode.PARAM_ERROR, "type is required");
        }
    }
}

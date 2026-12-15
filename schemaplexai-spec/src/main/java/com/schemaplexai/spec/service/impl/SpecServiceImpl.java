package com.schemaplexai.spec.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.domain.SpecStatus;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecTemplate;
import com.schemaplexai.spec.entity.SfSpecVersion;
import com.schemaplexai.spec.mapper.SfSpecMapper;
import com.schemaplexai.spec.mapper.SfSpecTemplateMapper;
import com.schemaplexai.spec.mapper.SfSpecVersionMapper;
import com.schemaplexai.spec.service.SpecChangeTracker;
import com.schemaplexai.spec.service.SpecService;
import com.schemaplexai.spec.util.SpecServerFields;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Transactional(rollbackFor = Exception.class)
@Service
@RequiredArgsConstructor
public class SpecServiceImpl extends ServiceImpl<SfSpecMapper, SfSpec> implements SpecService {

    private final SfSpecMapper specMapper;
    private final SfSpecVersionMapper specVersionMapper;
    private final SfSpecTemplateMapper specTemplateMapper;
    private final SpecChangeTracker changeTracker;

    private static final String SPEC_PREFIX = "Spec ";
    private static final String CONCURRENT_RETRY_SUFFIX = " was modified concurrently; reload and retry";

    @Override
    public SfSpec createSpec(SfSpec spec) {
        if (spec == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "spec is required");
        }
        // Server-controlled columns (id / tenant / deleted / audit stamps /
        // optimistic-lock version) never come from the request body.
        SpecServerFields.clearForCreate(spec);
        spec.setVersion(null);
        // Lifecycle always starts in draft; a client-supplied status cannot
        // shortcut the draft -> in_review -> approved -> published chain.
        spec.setStatus(SpecStatus.DRAFT);
        specMapper.insert(spec);
        changeTracker.recordCreation(spec);
        log.info("Created spec {} in status draft", spec.getId());
        return spec;
    }

    @Override
    public boolean updateSpec(Long id, SfSpec update) {
        if (id == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "specId is required");
        }
        if (update == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "spec is required");
        }
        SfSpec existing = specMapper.selectById(id);
        if (existing == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND);
        }
        // Edit guard (spec-management §3.1): only drafts are editable.
        if (!SpecStatus.isEditable(existing.getStatus())) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    specMessage(id, " is not editable in status " + existing.getStatus()));
        }
        // Optimistic lock (spec-management §7): a client editing from an older
        // revision must not silently overwrite newer content.
        if (update.getVersion() != null && !update.getVersion().equals(existing.getVersion())) {
            throw new BaseException(ResultCode.CONFLICT,
                    specMessage(id, " was modified concurrently; expected version "
                            + update.getVersion() + " but found " + existing.getVersion()));
        }
        // Change audit (spec-management §4.3): capture the pre-edit state so
        // the field-level diff can be recorded once the update succeeds.
        SfSpec before = SpecChangeTracker.snapshot(existing);
        if (update.getTitle() != null) {
            existing.setTitle(update.getTitle());
        }
        if (update.getType() != null) {
            existing.setType(update.getType());
        }
        if (update.getContent() != null) {
            existing.setContent(update.getContent());
        }
        // status is a lifecycle field: never rewritten by a plain update.
        existing.setUpdatedAt(LocalDateTime.now());
        int rows = specMapper.updateById(existing);
        if (rows == 0) {
            // @Version WHERE-clause matched nothing: a concurrent writer won.
            throw concurrentModificationConflict(id);
        }
        changeTracker.recordUpdate(before, existing, null);
        return true;
    }

    @Override
    public SfSpecVersion publishSpec(Long specId) {
        validateSpecId(specId);
        SfSpec spec = specMapper.selectById(specId);
        if (spec == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND);
        }

        // Review NEW-06: publishing requires an approved review decision —
        // draft/in_review/rejected/archived specs must not go straight to
        // published, which would bypass the review workflow.
        if (!SpecStatus.APPROVED.equals(spec.getStatus())) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    specMessage(specId, " cannot be published from status '"
                            + spec.getStatus() + "'; it must be approved first"));
        }

        SfSpec before = SpecChangeTracker.snapshot(spec);
        spec.setStatus(SpecStatus.PUBLISHED);
        spec.setUpdatedAt(LocalDateTime.now());
        int rows = specMapper.updateById(spec);
        if (rows == 0) {
            throw concurrentModificationConflict(specId);
        }

        SfSpecVersion latest = selectLatestVersion(specId);
        int nextVersionNumber = latest == null || latest.getVersion() == null ? 1 : latest.getVersion() + 1;

        SfSpecVersion version = new SfSpecVersion();
        version.setSpecId(specId);
        version.setVersion(nextVersionNumber);
        version.setContent(spec.getContent());
        version.setChangeLog("Published version " + nextVersionNumber);
        try {
            specVersionMapper.insert(version);
        } catch (DuplicateKeyException e) {
            // Lost a concurrent publish to the UNIQUE(spec_id, version) guard:
            // surface a business CONFLICT instead of a 500. The transaction
            // rollback also reverts the status change above.
            throw new BaseException(ResultCode.CONFLICT,
                    "Version " + nextVersionNumber + " was created concurrently for spec " + specId);
        }
        changeTracker.recordUpdate(before, spec, version.getId());

        log.info("Published spec {} with version {}", specId, nextVersionNumber);
        return version;
    }

    @Override
    public boolean archiveSpec(Long specId) {
        validateSpecId(specId);
        SfSpec spec = selectSpecOrThrow(specId);
        SfSpec before = SpecChangeTracker.snapshot(spec);
        spec.setStatus(SpecStatus.ARCHIVED);
        spec.setUpdatedAt(LocalDateTime.now());
        int rows = specMapper.updateById(spec);
        if (rows == 0) {
            throw concurrentModificationConflict(specId);
        }
        changeTracker.recordUpdate(before, spec, null);
        log.info("Archived spec {}", specId);
        return true;
    }

    @Override
    public SfSpec submitForReview(Long specId) {
        validateSpecId(specId);
        SfSpec spec = selectSpecOrThrow(specId);
        // Only drafts enter review; every other state (in_review, approved,
        // published, archived, rejected) is rejected before any write.
        if (!SpecStatus.isEditable(spec.getStatus())) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    specMessage(specId, " cannot be submitted for review from status '"
                            + spec.getStatus() + "'; only draft can be submitted"));
        }
        SfSpec before = SpecChangeTracker.snapshot(spec);
        spec.setStatus(SpecStatus.IN_REVIEW);
        spec.setUpdatedAt(LocalDateTime.now());
        int rows = specMapper.updateById(spec);
        if (rows == 0) {
            throw concurrentModificationConflict(specId);
        }
        changeTracker.recordUpdate(before, spec, null);
        log.info("Submitted spec {} for review", specId);
        return spec;
    }

    @Override
    public SfSpec rollbackSpec(Long specId, Long versionId) {
        validateSpecId(specId);
        if (versionId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "versionId is required");
        }
        SfSpec spec = specMapper.selectById(specId);
        if (spec == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND);
        }
        // Rollback source whitelist: rejected/archived are terminal and
        // null/unknown statuses are never valid sources. Checked before the
        // version snapshot is read or any row is written.
        if (!SpecStatus.isRollbackSource(spec.getStatus())) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    specMessage(specId, " cannot be rolled back from status '"
                            + spec.getStatus() + "'"));
        }
        SfSpecVersion snapshot = specVersionMapper.selectById(versionId);
        if (snapshot == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND, "Spec version not found: " + versionId);
        }
        if (!specId.equals(snapshot.getSpecId())) {
            throw new BaseException(ResultCode.PARAM_ERROR, "Version " + versionId + " belongs to a different spec");
        }

        // Restore the historical snapshot as a new editable draft. The
        // snapshot itself is immutable; only the working document moves.
        SfSpec before = SpecChangeTracker.snapshot(spec);
        spec.setContent(snapshot.getContent());
        spec.setStatus(SpecStatus.DRAFT);
        spec.setUpdatedAt(LocalDateTime.now());
        int rows = specMapper.updateById(spec);
        if (rows == 0) {
            throw concurrentModificationConflict(specId);
        }

        // A rollback is recorded as a NEW snapshot with the next version
        // number: the historical number is never reused (UNIQUE(spec_id,
        // version) would reject it, and the snapshot itself is immutable).
        SfSpecVersion latest = selectLatestVersion(specId);
        int nextVersionNumber = latest == null || latest.getVersion() == null ? 1 : latest.getVersion() + 1;
        SfSpecVersion rollbackVersion = new SfSpecVersion();
        rollbackVersion.setSpecId(specId);
        rollbackVersion.setVersion(nextVersionNumber);
        rollbackVersion.setContent(snapshot.getContent());
        rollbackVersion.setChangeLog("Rolled back to version " + snapshot.getVersion());
        try {
            specVersionMapper.insert(rollbackVersion);
        } catch (DuplicateKeyException e) {
            throw new BaseException(ResultCode.CONFLICT,
                    "Version " + nextVersionNumber + " was created concurrently for spec " + specId);
        }

        changeTracker.recordUpdate(before, spec, rollbackVersion.getId());
        log.info("Rolled back spec {} to version snapshot {} as new version {}",
                specId, versionId, nextVersionNumber);
        return spec;
    }

    @Override
    public Optional<SfSpecVersion> getLatestVersion(Long specId) {
        validateSpecId(specId);
        return Optional.ofNullable(selectLatestVersion(specId));
    }

    @Override
    public List<SfSpecVersion> compareVersions(Long specId, String versionA, String versionB) {
        validateSpecId(specId);
        int parsedVersionA = parseVersion(versionA, "versionA");
        int parsedVersionB = parseVersion(versionB, "versionB");
        LambdaQueryWrapper<SfSpecVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SfSpecVersion::getSpecId, specId);
        wrapper.and(w -> w.eq(SfSpecVersion::getVersion, parsedVersionA)
                .or().eq(SfSpecVersion::getVersion, parsedVersionB));
        return specVersionMapper.selectList(wrapper);
    }

    @Override
    public SfSpec createFromTemplate(Long templateId, String title, String type) {
        validateTemplateId(templateId);
        validateSpecTitle(title);
        validateSpecType(type);
        SfSpecTemplate template = specTemplateMapper.selectById(templateId);
        if (template == null) {
            throw new BaseException(ResultCode.NOT_FOUND, "Template not found");
        }

        SfSpec spec = new SfSpec();
        spec.setTitle(title);
        spec.setType(type);
        spec.setStatus(SpecStatus.DRAFT);
        spec.setContent(template.getContent());
        specMapper.insert(spec);
        changeTracker.recordCreation(spec);

        log.info("Created spec {} from template {}", spec.getId(), templateId);
        return spec;
    }

    @Override
    public boolean deleteSpec(Long id) {
        validateSpecId(id);
        SfSpec existing = selectSpecOrThrow(id);
        int rows = specMapper.deleteById(id);
        if (rows > 0) {
            // §4.3 DELETE trail: keep the title so the audit row alone says
            // which document was removed.
            changeTracker.recordDeletion(existing);
        }
        log.info("Deleted spec {}", id);
        return rows > 0;
    }

    /**
     * Latest version row of the spec. LIMIT 1: a spec may already have several
     * version rows; without it MyBatis-Plus selectOne throws on multi-row
     * results.
     */
    private SfSpecVersion selectLatestVersion(Long specId) {
        LambdaQueryWrapper<SfSpecVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SfSpecVersion::getSpecId, specId);
        wrapper.orderByDesc(SfSpecVersion::getVersion).last("LIMIT 1");
        return specVersionMapper.selectOne(wrapper);
    }

    private void validateSpecId(Long specId) {
        if (specId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "specId is required");
        }
    }

    private static String specMessage(Long specId, String detail) {
        return SPEC_PREFIX + specId + detail;
    }

    private static BaseException concurrentModificationConflict(Long specId) {
        return new BaseException(ResultCode.CONFLICT, specMessage(specId, CONCURRENT_RETRY_SUFFIX));
    }

    private SfSpec selectSpecOrThrow(Long specId) {
        SfSpec spec = specMapper.selectById(specId);
        if (spec == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND);
        }
        return spec;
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

    /**
     * Parse an HTTP string version into the INT column value. Non-numeric or
     * non-positive input is a client error (PARAM_ERROR).
     */
    private int parseVersion(String version, String fieldName) {
        if (version == null || version.isBlank()) {
            throw new BaseException(ResultCode.PARAM_ERROR, fieldName + " is required");
        }
        int parsed;
        try {
            parsed = Integer.parseInt(version.trim());
        } catch (NumberFormatException e) {
            throw new BaseException(ResultCode.PARAM_ERROR,
                    fieldName + " must be a positive integer, got: " + version);
        }
        if (parsed < 1) {
            throw new BaseException(ResultCode.PARAM_ERROR,
                    fieldName + " must be a positive integer, got: " + version);
        }
        return parsed;
    }
}

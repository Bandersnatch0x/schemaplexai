package com.schemaplexai.spec.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.domain.SpecStatus;
import com.schemaplexai.spec.dto.DiffHunk;
import com.schemaplexai.spec.dto.SpecDiffResult;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecVersion;
import com.schemaplexai.spec.mapper.SfSpecMapper;
import com.schemaplexai.spec.mapper.SfSpecVersionMapper;
import com.schemaplexai.spec.service.SpecChangeTracker;
import com.schemaplexai.spec.service.SpecVersionService;
import com.schemaplexai.spec.util.SpecDiffUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Transactional(rollbackFor = Exception.class)
@Service
@RequiredArgsConstructor
public class SpecVersionServiceImpl extends ServiceImpl<SfSpecVersionMapper, SfSpecVersion> implements SpecVersionService {

    private final SfSpecMapper specMapper;
    private final SpecChangeTracker changeTracker;

    @Override
    public SpecDiffResult diff(Long versionAId, Long versionBId) {
        if (versionAId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "versionAId is required");
        }
        if (versionBId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "versionBId is required");
        }
        SfSpecVersion vA = baseMapper.selectById(versionAId);
        SfSpecVersion vB = baseMapper.selectById(versionBId);

        if (vA == null || vB == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND, "Spec version not found");
        }

        if (!vA.getSpecId().equals(vB.getSpecId())) {
            throw new BaseException(ResultCode.PARAM_ERROR, "Versions belong to different specs");
        }

        List<DiffHunk> hunks = SpecDiffUtil.diff(vA.getContent(), vB.getContent());
        return new SpecDiffResult(vA.getSpecId(), versionAId, versionBId, hunks);
    }

    @Override
    public SfSpecVersion createVersion(Long specId, String version, String content, String changeLog) {
        if (specId == null) {
            throw new BaseException(ResultCode.PARAM_ERROR, "specId is required");
        }
        int versionNumber = parseVersionNumber(version);
        SfSpec spec = specMapper.selectById(specId);
        if (spec == null) {
            throw new BaseException(ResultCode.SPEC_NOT_FOUND, "Spec not found: " + specId);
        }
        // Edit guard (spec-management §3.1 + G4 owner decision): creating a
        // version overwrites the spec's current content, so it follows the
        // edit rule — drafts are editable, and a published spec may start a
        // new revision (the new snapshot moves it back to draft). Any other
        // state (approved, in_review, archived, rejected) stays closed.
        // Checked before any write: a rejected call must not insert a version
        // row or touch the spec.
        boolean draftEdit = SpecStatus.isEditable(spec.getStatus());
        boolean publishedRevision = SpecStatus.PUBLISHED.equals(spec.getStatus());
        if (!draftEdit && !publishedRevision) {
            throw new BaseException(ResultCode.FORBIDDEN,
                    "Spec " + specId + " cannot create a new version in status " + spec.getStatus());
        }

        // A version number is unique per spec (UNIQUE(spec_id, version)).
        // A duplicate is a client-visible CONFLICT, never a silent overwrite.
        LambdaQueryWrapper<SfSpecVersion> duplicate = new LambdaQueryWrapper<>();
        duplicate.eq(SfSpecVersion::getSpecId, specId)
                .eq(SfSpecVersion::getVersion, versionNumber);
        if (baseMapper.selectCount(duplicate) > 0) {
            throw new BaseException(ResultCode.CONFLICT,
                    "Version " + versionNumber + " already exists for spec " + specId);
        }

        SfSpecVersion specVersion = new SfSpecVersion();
        specVersion.setSpecId(specId);
        specVersion.setVersion(versionNumber);
        specVersion.setContent(content);
        specVersion.setChangeLog(changeLog);
        try {
            baseMapper.insert(specVersion);
        } catch (DuplicateKeyException e) {
            // Lost the race between the check above and the insert.
            throw new BaseException(ResultCode.CONFLICT,
                    "Version " + versionNumber + " already exists for spec " + specId);
        }

        // Update spec content and status: a new version means the spec's
        // current content diverges from any published snapshot -> draft.
        SfSpec before = SpecChangeTracker.snapshot(spec);
        spec.setContent(content);
        spec.setStatus(SpecStatus.DRAFT);
        int rows = specMapper.updateById(spec);
        if (rows == 0) {
            // @Version guard matched nothing: concurrent modification. The
            // surrounding transaction also rolls back the snapshot insert.
            throw new BaseException(ResultCode.CONFLICT,
                    "Spec " + specId + " was modified concurrently; reload and retry");
        }
        changeTracker.recordUpdate(before, spec, specVersion.getId());

        log.info("Created version {} for spec {}", versionNumber, specId);
        return specVersion;
    }

    /**
     * Parse the HTTP string version into the INT column value. Non-numeric or
     * non-positive input is a client error; it must never be silently mapped
     * onto a default version number.
     */
    private int parseVersionNumber(String version) {
        if (version == null || version.isBlank()) {
            throw new BaseException(ResultCode.PARAM_ERROR, "version is required");
        }
        int parsed;
        try {
            parsed = Integer.parseInt(version.trim());
        } catch (NumberFormatException e) {
            throw new BaseException(ResultCode.PARAM_ERROR,
                    "version must be a positive integer, got: " + version);
        }
        if (parsed < 1) {
            throw new BaseException(ResultCode.PARAM_ERROR,
                    "version must be a positive integer, got: " + version);
        }
        return parsed;
    }

    @Override
    public boolean updateVersion(Long id, SfSpecVersion version) {
        // Version snapshots are immutable audit records (spec-management §3).
        // A historical snapshot must never be overwritten in place; create a
        // new version instead.
        throw new BaseException(ResultCode.FORBIDDEN,
                "Spec version snapshots are immutable; create a new version instead of editing version " + id);
    }

    @Override
    public boolean deleteVersion(Long id) {
        // Same immutability contract as updateVersion: a published snapshot is
        // the audit trail of what was approved, so it cannot be erased.
        throw new BaseException(ResultCode.FORBIDDEN,
                "Spec version snapshots are immutable; archive the spec instead of deleting version " + id);
    }
}

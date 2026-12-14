package com.schemaplexai.spec.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.schemaplexai.spec.dto.SpecDiffResult;
import com.schemaplexai.spec.entity.SfSpecVersion;

public interface SpecVersionService extends IService<SfSpecVersion> {

    SpecDiffResult diff(Long versionAId, Long versionBId);

    /**
     * Create a version snapshot. The version arrives as an HTTP string but is
     * parsed and validated here: non-numeric or non-positive values are
     * rejected with PARAM_ERROR (the column is INT).
     */
    SfSpecVersion createVersion(Long specId, String version, String content, String changeLog);

    /**
     * Update a version snapshot. Version snapshots are immutable audit
     * records, so updates are always rejected with FORBIDDEN. Create a new
     * version instead of editing a historical snapshot.
     *
     * @param id      the version id
     * @param version the attempted new state (ignored)
     * @return never returns normally; always throws
     */
    boolean updateVersion(Long id, SfSpecVersion version);

    /**
     * Delete a version snapshot. Snapshots are immutable audit records, so
     * deletion is always rejected with FORBIDDEN as well; archive the owning
     * spec instead of erasing its history.
     *
     * @param id the version id
     * @return never returns normally; always throws
     */
    boolean deleteVersion(Long id);
}

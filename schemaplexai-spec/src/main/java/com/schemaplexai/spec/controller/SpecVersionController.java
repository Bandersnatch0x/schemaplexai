package com.schemaplexai.spec.controller;

import com.schemaplexai.common.page.PageParam;
import com.schemaplexai.common.result.Result;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.model.dto.PageResult;
import com.schemaplexai.spec.dto.SpecDiffResult;
import com.schemaplexai.spec.entity.SfSpecVersion;
import com.schemaplexai.spec.security.SpecAuthorities;
import com.schemaplexai.spec.service.SpecVersionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/spec/versions")
@RequiredArgsConstructor
@Tag(name = "规格版本管理")
public class SpecVersionController {

    private final SpecVersionService specVersionService;

    @Operation(summary = "创建规格版本（draft/published 可创建；published 创建后回到 draft，其余状态 FORBIDDEN）")
    @PostMapping
    @PreAuthorize(SpecAuthorities.HAS_WRITE)
    public Result<Long> create(@RequestBody SfSpecVersion version) {
        // Route through createVersion: the raw save() skipped version validation
        // and never moved the owning spec back to draft.
        SfSpecVersion created = specVersionService.createVersion(version.getSpecId(),
                version.getVersion() == null ? null : String.valueOf(version.getVersion()),
                version.getContent(), version.getChangeLog());
        return Result.success(created.getId());
    }

    @Operation(summary = "更新规格版本")
    @PutMapping("/{id}")
    @PreAuthorize(SpecAuthorities.HAS_WRITE)
    public Result<Boolean> update(@PathVariable Long id, @RequestBody SfSpecVersion version) {
        return Result.success(specVersionService.updateVersion(id, version));
    }

    @Operation(summary = "删除规格版本（快照不可变，始终返回 403）")
    @DeleteMapping("/{id}")
    @PreAuthorize(SpecAuthorities.HAS_DELETE)
    public Result<Boolean> delete(@PathVariable Long id) {
        // Version snapshots are immutable audit records: deletion conflicts
        // with the snapshot contract, so it is rejected with business code 403.
        return Result.success(specVersionService.deleteVersion(id));
    }

    @Operation(summary = "获取规格版本详情")
    @GetMapping("/{id}")
    public Result<SfSpecVersion> get(@PathVariable Long id) {
        SfSpecVersion version = specVersionService.getById(id);
        if (version == null) {
            return Result.error(ResultCode.NOT_FOUND);
        }
        return Result.success(version);
    }

    @Operation(summary = "分页查询规格版本")
    @GetMapping("/page")
    public Result<PageResult<SfSpecVersion>> page(PageParam pageParam) {
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<SfSpecVersion> page = specVersionService.page(
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(pageParam.getCurrent(), pageParam.getSize()));
        return Result.success(PageResult.of(page.getRecords(), page.getTotal(), pageParam.getCurrent(), pageParam.getSize()));
    }

    @Operation(summary = "对比版本差异")
    @GetMapping("/diff")
    public Result<SpecDiffResult> diff(@RequestParam Long versionAId, @RequestParam Long versionBId) {
        return Result.success(specVersionService.diff(versionAId, versionBId));
    }

    @Operation(summary = "创建并发布规格版本（同创建语义：draft/published 可创建）")
    @PostMapping("/publish")
    @PreAuthorize(SpecAuthorities.HAS_WRITE)
    public Result<SfSpecVersion> publish(@RequestParam Long specId,
                                          @RequestParam String version,
                                          @RequestParam String content,
                                          @RequestParam(required = false) String changeLog) {
        return Result.success(specVersionService.createVersion(specId, version, content, changeLog));
    }
}

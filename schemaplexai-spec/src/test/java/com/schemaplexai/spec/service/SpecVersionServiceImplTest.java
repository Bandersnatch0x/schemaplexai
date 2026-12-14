package com.schemaplexai.spec.service;

import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.dto.SpecDiffResult;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecVersion;
import com.schemaplexai.spec.mapper.SfSpecMapper;
import com.schemaplexai.spec.mapper.SfSpecVersionMapper;
import com.schemaplexai.spec.service.SpecChangeTracker;
import com.schemaplexai.spec.service.impl.SpecVersionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SpecVersionServiceImplTest {

    @Mock
    private SfSpecMapper specMapper;

    @Mock
    private SfSpecVersionMapper specVersionMapper;

    @Mock
    private SpecChangeTracker changeTracker;

    @InjectMocks
    private SpecVersionServiceImpl specVersionService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(specVersionService, "baseMapper", specVersionMapper);
    }

    // ------------------------------------------------------------------
    // diff
    // ------------------------------------------------------------------

    @Test
    void diff_nullVersionAId_throwsParamErrorWithoutLookup() {
        assertThatThrownBy(() -> specVersionService.diff(null, 2L))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(specVersionMapper, never()).selectById(any());
    }

    @Test
    void diff_nullVersionBId_throwsParamErrorWithoutLookup() {
        assertThatThrownBy(() -> specVersionService.diff(1L, null))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(specVersionMapper, never()).selectById(any());
    }

    @Test
    void diff_versionANull_throwsSpecNotFound() {
        when(specVersionMapper.selectById(1L)).thenReturn(null);
        when(specVersionMapper.selectById(2L)).thenReturn(new SfSpecVersion());

        assertThatThrownBy(() -> specVersionService.diff(1L, 2L))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.SPEC_NOT_FOUND.getCode());
    }

    @Test
    void diff_versionBNull_throwsSpecNotFound() {
        when(specVersionMapper.selectById(1L)).thenReturn(new SfSpecVersion());
        when(specVersionMapper.selectById(2L)).thenReturn(null);

        assertThatThrownBy(() -> specVersionService.diff(1L, 2L))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.SPEC_NOT_FOUND.getCode());
    }

    @Test
    void diff_differentSpecs_throwsParamError() {
        SfSpecVersion vA = new SfSpecVersion();
        vA.setSpecId(1L);
        vA.setContent("old");
        SfSpecVersion vB = new SfSpecVersion();
        vB.setSpecId(2L);
        vB.setContent("new");
        when(specVersionMapper.selectById(1L)).thenReturn(vA);
        when(specVersionMapper.selectById(2L)).thenReturn(vB);

        assertThatThrownBy(() -> specVersionService.diff(1L, 2L))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void diff_sameSpecs_returnsDiffResult() {
        SfSpecVersion vA = new SfSpecVersion();
        vA.setSpecId(1L);
        vA.setContent("line1\nline2");
        SfSpecVersion vB = new SfSpecVersion();
        vB.setSpecId(1L);
        vB.setContent("line1\nline3");
        when(specVersionMapper.selectById(1L)).thenReturn(vA);
        when(specVersionMapper.selectById(2L)).thenReturn(vB);

        SpecDiffResult result = specVersionService.diff(1L, 2L);

        assertThat(result.getSpecId()).isEqualTo(1L);
        assertThat(result.getVersionAId()).isEqualTo(1L);
        assertThat(result.getVersionBId()).isEqualTo(2L);
        assertThat(result.getHunks()).isNotNull();
    }

    // ------------------------------------------------------------------
    // createVersion
    // ------------------------------------------------------------------

    @Test
    void createVersion_nullSpecId_throwsParamErrorWithoutLookup() {
        assertThatThrownBy(() -> specVersionService.createVersion(null, "1", "content", "initial"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(specMapper, never()).selectById(any());
        verify(specVersionMapper, never()).insert(any());
    }

    @Test
    void createVersion_nullVersion_throwsParamErrorWithoutLookup() {
        assertThatThrownBy(() -> specVersionService.createVersion(1L, null, "content", "initial"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(specMapper, never()).selectById(any());
        verify(specVersionMapper, never()).insert(any());
    }

    @Test
    void createVersion_blankVersion_throwsParamErrorWithoutLookup() {
        assertThatThrownBy(() -> specVersionService.createVersion(1L, " ", "content", "initial"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(specMapper, never()).selectById(any());
        verify(specVersionMapper, never()).insert(any());
    }

    @Test
    void createVersion_specNotFound_throwsSpecNotFound() {
        when(specMapper.selectById(1L)).thenReturn(null);

        assertThatThrownBy(() -> specVersionService.createVersion(1L, "1", "content", "initial"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.SPEC_NOT_FOUND.getCode());
    }

    @Test
    void createVersion_nonNumericVersion_throwsParamErrorWithoutLookup() {
        assertThatThrownBy(() -> specVersionService.createVersion(1L, "v1", "content", "initial"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(specMapper, never()).selectById(any());
        verify(specVersionMapper, never()).insert(any());
    }

    @Test
    void createVersion_success_createsVersionAndUpdatesSpec() {
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("draft");
        when(specMapper.selectById(1L)).thenReturn(spec);
        when(specVersionMapper.insert(any())).thenReturn(1);
        when(specMapper.updateById(spec)).thenReturn(1);

        SfSpecVersion result = specVersionService.createVersion(1L, "7", "new content", "first version");

        assertThat(result.getSpecId()).isEqualTo(1L);
        assertThat(result.getVersion()).isEqualTo(7);
        assertThat(result.getContent()).isEqualTo("new content");
        assertThat(result.getChangeLog()).isEqualTo("first version");
        assertThat(spec.getContent()).isEqualTo("new content");
        assertThat(spec.getStatus()).isEqualTo("draft");
        verify(specMapper).updateById(spec);
        verify(specVersionMapper).insert(any());
        verify(changeTracker).recordUpdate(any(SfSpec.class), eq(spec), isNull());
    }

    @Test
    void createVersion_publishedSpec_startsNewRevisionAndMovesBackToDraft() {
        // G4 owner decision: a published spec may start a new revision; the
        // new snapshot moves the working document back to draft.
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("published");
        spec.setContent("published content");
        when(specMapper.selectById(1L)).thenReturn(spec);
        when(specVersionMapper.insert(any())).thenReturn(1);
        when(specMapper.updateById(spec)).thenReturn(1);

        SfSpecVersion result = specVersionService.createVersion(1L, "2", "revised content", "new revision");

        assertThat(result.getVersion()).isEqualTo(2);
        assertThat(result.getContent()).isEqualTo("revised content");
        assertThat(spec.getContent()).isEqualTo("revised content");
        assertThat(spec.getStatus()).isEqualTo("draft");
        verify(specVersionMapper).insert(any());
        verify(specMapper).updateById(spec);
    }

    @Test
    void createVersion_archivedSpec_throwsForbiddenWithoutWrites() {
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("archived");
        spec.setContent("archived content");
        when(specMapper.selectById(1L)).thenReturn(spec);

        assertThatThrownBy(() -> specVersionService.createVersion(1L, "2", "tampered", "edit"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.FORBIDDEN.getCode());

        assertThat(spec.getContent()).isEqualTo("archived content");
        assertThat(spec.getStatus()).isEqualTo("archived");
        verify(specVersionMapper, never()).insert(any());
        verify(specMapper, never()).updateById(any());
    }

    @Test
    void createVersion_duplicateVersion_throwsConflictWithoutSecondInsert() {
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("draft");
        spec.setContent("current content");
        when(specMapper.selectById(1L)).thenReturn(spec);
        when(specVersionMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> specVersionService.createVersion(1L, "2", "tampered", "duplicate"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.CONFLICT.getCode());

        assertThat(spec.getContent()).isEqualTo("current content");
        assertThat(spec.getStatus()).isEqualTo("draft");
        verify(specVersionMapper, never()).insert(any());
        verify(specMapper, never()).updateById(any());
    }

    @Test
    void createVersion_duplicateKeyOnConcurrentInsert_throwsConflict() {
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("draft");
        when(specMapper.selectById(1L)).thenReturn(spec);
        when(specVersionMapper.selectCount(any())).thenReturn(0L);
        when(specVersionMapper.insert(any())).thenThrow(new DuplicateKeyException("dup"));

        assertThatThrownBy(() -> specVersionService.createVersion(1L, "2", "content", "log"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.CONFLICT.getCode());

        verify(specMapper, never()).updateById(any());
    }

    @Test
    void createVersion_concurrentModification_throwsConflict() {
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("draft");
        when(specMapper.selectById(1L)).thenReturn(spec);
        when(specVersionMapper.insert(any())).thenReturn(1);
        when(specMapper.updateById(spec)).thenReturn(0);

        // G1 made the HTTP contract numeric ("v1" is a PARAM_ERROR), so the
        // 0-row conflict path is reached with a valid numeric version.
        assertThatThrownBy(() -> specVersionService.createVersion(1L, "1", "new content", "first version"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.CONFLICT.getCode());
    }

    // ------------------------------------------------------------------
    // updateVersion (immutability)
    // ------------------------------------------------------------------

    @Test
    void updateVersion_alwaysThrowsForbidden_snapshotsImmutable() {
        SfSpecVersion attempt = new SfSpecVersion();
        attempt.setContent("tampered");

        assertThatThrownBy(() -> specVersionService.updateVersion(1L, attempt))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.FORBIDDEN.getCode());

        verify(specVersionMapper, never()).updateById(any());
    }

    @Test
    void deleteVersion_alwaysThrowsForbidden_snapshotsImmutable() {
        assertThatThrownBy(() -> specVersionService.deleteVersion(1L))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.FORBIDDEN.getCode());

        verifyNoInteractions(specVersionMapper);
    }
}

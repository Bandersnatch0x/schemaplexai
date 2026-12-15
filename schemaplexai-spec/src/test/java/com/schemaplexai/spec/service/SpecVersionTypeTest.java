package com.schemaplexai.spec.service;

import com.schemaplexai.common.exception.BaseException;
import com.schemaplexai.common.result.ResultCode;
import com.schemaplexai.spec.entity.SfSpec;
import com.schemaplexai.spec.entity.SfSpecVersion;
import com.schemaplexai.spec.mapper.SfSpecMapper;
import com.schemaplexai.spec.mapper.SfSpecTemplateMapper;
import com.schemaplexai.spec.mapper.SfSpecVersionMapper;
import com.schemaplexai.spec.service.SpecChangeTracker;
import com.schemaplexai.spec.service.impl.SpecServiceImpl;
import com.schemaplexai.spec.service.impl.SpecVersionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pins the sf_spec_version.version contract: INT in DDL, Integer in the
 * entity, string only at the HTTP boundary and parsed in the service layer.
 */
@ExtendWith(MockitoExtension.class)
class SpecVersionTypeTest {

    @Mock
    private SfSpecMapper specMapper;

    @Mock
    private SfSpecVersionMapper specVersionMapper;

    @Mock
    private SfSpecTemplateMapper specTemplateMapper;

    @Mock
    private SpecChangeTracker changeTracker;

    @InjectMocks
    private SpecVersionServiceImpl specVersionService;

    @InjectMocks
    private SpecServiceImpl specService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(specVersionService, "baseMapper", specVersionMapper);
        ReflectionTestUtils.setField(specService, "baseMapper", specMapper);
    }

    @Test
    void versionField_isInteger() throws NoSuchFieldException {
        assertThat(SfSpecVersion.class.getDeclaredField("version").getType())
                .isEqualTo(Integer.class);
    }

    @Test
    void createVersion_nonNumeric_returnsParamError() {
        assertThatThrownBy(() -> specVersionService.createVersion(1L, "v1", "content", "log"))
                .isInstanceOf(BaseException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(specVersionMapper, never()).insert(any());
    }

    @Test
    void createVersion_numeric_storesIntegerVersion() {
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("draft");
        when(specMapper.selectById(1L)).thenReturn(spec);
        when(specVersionMapper.insert(any())).thenReturn(1);
        when(specMapper.updateById(spec)).thenReturn(1);

        SfSpecVersion result = specVersionService.createVersion(1L, "7", "content", "log");

        assertThat(result.getVersion()).isEqualTo(7);
        ArgumentCaptor<SfSpecVersion> captor = ArgumentCaptor.forClass(SfSpecVersion.class);
        verify(specVersionMapper).insert(captor.capture());
        assertThat(captor.getValue().getVersion()).isEqualTo(7);
    }

    @Test
    void publishSpec_withExistingVersion7_createsVersion8() {
        SfSpec spec = new SfSpec();
        spec.setId(1L);
        spec.setStatus("approved");
        spec.setContent("content");
        when(specMapper.selectById(1L)).thenReturn(spec);
        when(specMapper.updateById(spec)).thenReturn(1);

        SfSpecVersion latest = new SfSpecVersion();
        latest.setVersion(7);
        when(specVersionMapper.selectOne(any())).thenReturn(latest);
        when(specVersionMapper.insert(any())).thenReturn(1);

        SfSpecVersion result = specService.publishSpec(1L);

        assertThat(result.getVersion()).isEqualTo(8);
        ArgumentCaptor<SfSpecVersion> captor = ArgumentCaptor.forClass(SfSpecVersion.class);
        verify(specVersionMapper).insert(captor.capture());
        assertThat(captor.getValue().getVersion()).isEqualTo(8);
    }
}

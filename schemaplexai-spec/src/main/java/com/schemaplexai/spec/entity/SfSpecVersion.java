package com.schemaplexai.spec.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.schemaplexai.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sf_spec_version")
public class SfSpecVersion extends BaseEntity {

    private Long specId;
    /**
     * Monotonic version number. The column is INT in sf_spec_version; the
     * HTTP boundary still accepts a string but the service layer parses it
     * and rejects non-numeric values.
     */
    private Integer version;
    private String content;
    private String changeLog;
}

package com.schemaplexai.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.schemaplexai.model.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "sf_tenant", autoResultMap = true)
public class SfTenant extends BaseEntity {

    private static final long serialVersionUID = 1L;

    // sf_tenant is a global table (see TenantLineInterceptor): these BaseEntity
    // columns do not exist on it.
    @TableField(exist = false)
    private String tenantId;

    @TableField(exist = false)
    private Long createdBy;

    @TableField(exist = false)
    private Long updatedBy;

    @TableField("name")
    private String name;

    @TableField("code")
    private String code;

    @TableField(value = "status", typeHandler = TenantStatusTypeHandler.class)
    private Integer status;

    @TableField("config_json")
    private String configJson;
}

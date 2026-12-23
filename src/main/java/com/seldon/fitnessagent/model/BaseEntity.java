package com.seldon.fitnessagent.model;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 所有业务实体的公共审计字段。
 *
 * <p>对应各表统一的 is_deleted / created_at / created_by / updated_at / updated_by。
 *
 * @author lyx-anning
 */
@Data
public class BaseEntity {

    /** 逻辑删除标志：false 正常，true 已删除 */
    private Boolean isDeleted;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 创建人（user_account.id，系统操作可空） */
    private Long createdBy;

    /** 修改时间 */
    private LocalDateTime updatedAt;

    /** 修改人（user_account.id，系统操作可空） */
    private Long updatedBy;
}

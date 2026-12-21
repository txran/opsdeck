package com.tang.wcg.opsdeck.common.mybatis;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 所有表的公共字段。下划线字段由 MyBatis-Plus 自动映射为小驼峰。
 * <p>
 * 逻辑删除与唯一索引的配合：deleted 删除时写入该行主键（而不是固定写 1），
 * 唯一索引建成 (业务字段, deleted)，同名的已删除行不会互相冲突。
 */
@Getter
@Setter
public abstract class BaseEntity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键，雪花 ID。19 位，超出 JavaScript 安全整数范围，接口输出时一律序列化为字符串。
     */
    @JsonSerialize(using = ToStringSerializer.class)
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 创建时间，由 MetaObjectHandler 在插入时写入 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 更新时间，由 MetaObjectHandler 在插入和更新时写入 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除：0 未删除，删除时写入本行主键 */
    @TableLogic(value = "0", delval = "id")
    private Long deleted;
}

package com.tang.wcg.opsdeck.common.result;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * 分页返回结构：{ "total": n, "list": [...] }。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private long total;
    private List<T> list;

    public static <T> PageResult<T> of(long total, List<T> list) {
        return new PageResult<>(total, list == null ? Collections.emptyList() : list);
    }

    /** 用数据库分页对象的总数，配合已转换成 VO 的当前页列表。 */
    public static <T> PageResult<T> of(IPage<?> page, List<T> list) {
        return of(page == null ? 0 : page.getTotal(), list);
    }

    public static <T> PageResult<T> empty() {
        return of(0, Collections.emptyList());
    }
}

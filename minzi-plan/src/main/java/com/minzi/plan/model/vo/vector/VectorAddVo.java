package com.minzi.plan.model.vo.vector;

import lombok.Data;

import java.io.Serializable;
import java.util.Map;

@Data
public class VectorAddVo implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 要进行向量化的文本内容 */
    private String content;

    /** 可选的来源标识，例如 plan、task、document */
    private String source;

    /** 可选的标题，会随向量一起保存 */
    private String title;

    /** 可选的附加元数据，会随向量一起保存并可用于检索过滤 */
    private Map<String, Object> metadata;
}

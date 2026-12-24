package com.minzi.plan.model.vo.document;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.io.Serializable;

/**
 * 文件表
 *
 * @author MinZi
 */
@Data
public class DocumentUpdateVo implements Serializable {

	private static final long serialVersionUID = 1L;

    /**
     * ID
     */
	private Long id;

    /**
     * 父文件夹ID
     */
	private Long pid;

    /**
     * 用户ID
     */
	private Long userId;

    /**
     * 文件名
     */
	private String name;

    /**
     * 文件类型 1 文档 2 文件夹
     */
	private Integer fileType;

    /**
     * 文档内容
     */
	private String content;

}
package com.minzi.plan.model.to.user;

import lombok.Data;

/**
 * 当前用户的数据概览。
 */
@Data
public class UserStatTo {

    private Long taskCount;

    private Long planCount;

    private Long docCount;

    private Long collectCount;
}

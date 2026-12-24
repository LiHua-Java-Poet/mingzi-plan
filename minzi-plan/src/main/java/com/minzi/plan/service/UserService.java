package com.minzi.plan.service;

import com.minzi.common.core.model.entity.UserEntity;
import com.minzi.common.core.query.R;
import com.minzi.common.core.service.BaseService;
import com.minzi.plan.model.to.sysMenu.SysMenuListTo;
import com.minzi.plan.model.to.user.UserListTo;
import com.minzi.plan.model.to.user.UserInfoTo;
import com.minzi.plan.model.to.user.UserLoginLogTo;
import com.minzi.plan.model.to.user.UserProfileTo;
import com.minzi.plan.model.to.user.UserStatTo;
import com.minzi.plan.model.vo.user.UserAvatarVo;
import com.minzi.plan.model.vo.user.UserPasswordUpdateVo;
import com.minzi.plan.model.vo.user.UserProfileUpdateVo;
import com.minzi.plan.model.vo.user.UserRegVo;
import com.minzi.plan.model.vo.user.UserSaveVo;
import com.minzi.plan.model.vo.user.UserUpdateVo;

import java.util.List;

public interface UserService extends BaseService<UserEntity, UserListTo, UserInfoTo, UserSaveVo, UserUpdateVo> {

    List<UserEntity> getList();

    R login(String userName, String password,String captchaCode,String timeToken);

    void reg(UserRegVo vo);

    /**
     * 获取到用户的菜单列表
     * @return
     */
    List<SysMenuListTo> getUserMenu();

    R appLogin(String userName, String password);

    /**
     * 获取当前登录用户的个人资料。
     */
    UserProfileTo getProfile();

    /**
     * 更新当前登录用户允许编辑的资料字段。
     */
    UserProfileTo updateProfile(UserProfileUpdateVo vo);

    /**
     * 更新当前登录用户的头像。
     */
    UserProfileTo updateAvatar(UserAvatarVo vo);

    /**
     * 获取当前用户的数据概览。
     */
    UserStatTo getStat();

    /**
     * 获取当前用户最近 10 条登录日志。
     */
    List<UserLoginLogTo> getLoginLogs();

    /**
     * 修改当前用户密码，并让当前登录 Token 失效。
     */
    void updatePassword(UserPasswordUpdateVo vo);
}

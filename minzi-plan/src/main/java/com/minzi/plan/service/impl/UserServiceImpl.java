package com.minzi.plan.service.impl;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.minzi.common.core.map.LambdaHashMap;
import com.minzi.common.core.model.entity.UserEntity;
import com.minzi.common.core.query.PageUtils;
import com.minzi.common.core.query.R;
import com.minzi.common.core.tools.EntityAct;
import com.minzi.common.core.tools.UserContext;
import com.minzi.common.utils.AppJwtUtil;
import com.minzi.common.utils.DateUtils;
import com.minzi.common.utils.EntityUtils;
import com.minzi.common.utils.StringUtils;
import com.minzi.plan.dao.UserDao;
import com.minzi.plan.dao.UserLoginLogDao;
import com.minzi.plan.model.entity.*;
import com.minzi.plan.model.enums.SysMenuEnums;
import com.minzi.plan.model.enums.UserEnums;
import com.minzi.plan.model.to.sysMenu.SysMenuListTo;
import com.minzi.plan.model.to.sysRole.SysRoleInfoTo;
import com.minzi.plan.model.to.sysRole.SysRoleListTo;
import com.minzi.plan.model.to.task.TaskItemTo;
import com.minzi.plan.model.to.task.TaskListTo;
import com.minzi.plan.model.to.user.UserInfoTo;
import com.minzi.plan.model.to.user.UserLoginLogTo;
import com.minzi.plan.model.to.user.UserListTo;
import com.minzi.plan.model.to.user.UserLoginTo;
import com.minzi.plan.model.to.user.UserProfileTo;
import com.minzi.plan.model.to.user.UserStatTo;
import com.minzi.plan.model.vo.user.UserAvatarVo;
import com.minzi.plan.model.vo.user.UserPasswordUpdateVo;
import com.minzi.plan.model.vo.user.UserProfileUpdateVo;
import com.minzi.plan.model.vo.user.UserRegVo;
import com.minzi.plan.model.vo.user.UserSaveVo;
import com.minzi.plan.model.vo.user.UserUpdateVo;
import com.minzi.plan.service.*;
import lombok.extern.java.Log;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

import static com.minzi.common.utils.MD5Utils.MD5Upper;

@Log
@Service
public class UserServiceImpl extends ServiceImpl<UserDao, UserEntity> implements UserService {


    @Resource
    private UserService userService;

    @Resource
    private UserLoginLogDao userLoginLogDao;

    @Resource
    RedisTemplate<String, Object> redisTemplate;

    @Resource
    private UserContext userContext;

    @Resource
    private SysRoleMenuService sysRoleMenuService;

    @Resource
    private SysUserRoleService sysUserRoleService;

    @Resource
    private SysRoleService sysRoleService;

    @Resource
    private SysMenuService sysMenuService;

    @Resource
    private TaskService taskService;

    @Resource
    private PlanService planService;

    @Resource
    private DocumentService documentService;

    @Resource
    private MessageService messageService;

    @Override
    public List<UserEntity> getList() {
        return userService.list();
    }


    @Override
    public R login(String userName, String password, String captchaCode, String timeToken) {
        //校验一次验证码是否正确
        //存一次redis
        ValueOperations<String, Object> redis = redisTemplate.opsForValue();
        R.dataParamsAssert(StringUtils.isEmpty(captchaCode), "请传入验证码");
        String captchaKey = "timeToken_" + timeToken;
        Object cachedCaptcha = redis.get(captchaKey);
        R.dataParamsAssert(cachedCaptcha == null || !captchaCode.equals(cachedCaptcha.toString()), "验证码错误或已过期");
        // 验证码一次有效，校验后立即删除，防止同一个验证码重复登录。
        redisTemplate.delete(captchaKey);

        List<UserEntity> list = userService.list(new LambdaQueryWrapper<UserEntity>().eq(UserEntity::getUserName, userName));
        if (list.isEmpty()) {
            return R.error(402, "用户名不存在");
        }
        UserEntity userEntity = list.get(0);
        String newPassword = MD5Upper(password, userEntity.getCreateTime().toString());

        if (userEntity.getStatus() == 2) {
            return R.error(-402, "该账号已停用");
        }

        String password1 = userEntity.getPassword();
        if (!password1.equals(newPassword)) {
            return R.error(406, "密码错误");
        }

        return createLoginSession(userEntity);
    }

    @Override
    public void reg(UserRegVo vo) {
        R.dataParamsAssert(vo == null, "请求参数不能为空");
        String userName = trimToNull(vo.getUserName());
        R.dataParamsAssert(StringUtils.isEmpty(userName), "用户名不能为空");
        R.dataParamsAssert(userName.length() < 2 || userName.length() > 20, "用户名长度需为 2~20 位");
        String account = trimToNull(vo.getAccount());
        if (account == null) account = userName;
        R.dataParamsAssert(account.length() < 2 || account.length() > 50, "账号长度需为 2~50 位");
        String password = vo.getPassword();
        R.dataParamsAssert(StringUtils.isEmpty(password), "密码不能为空");
        R.dataParamsAssert(password.length() < 6 || password.length() > 20, "密码长度需为 6~20 位");
        String name = trimToNull(vo.getName());
        if (name == null) name = userName;
        R.dataParamsAssert(name.length() > 50, "显示名称不能超过 50 个字符");
        String phone = trimToNull(vo.getPhone());
        R.dataParamsAssert(phone != null && !phone.matches("^1[3-9]\\d{9}$"), "手机号格式不正确");

        // 登录使用 userName，账号也作为唯一标识；两个字段均不能与其他账号冲突。
        final String registerUserName = userName;
        final String registerAccount = account;
        long duplicateCount = userService.count(new LambdaQueryWrapper<UserEntity>()
                .and(wrapper -> wrapper.eq(UserEntity::getUserName, registerUserName)
                        .or().eq(UserEntity::getAccount, registerUserName)
                        .or().eq(UserEntity::getUserName, registerAccount)
                        .or().eq(UserEntity::getAccount, registerAccount)));
        R.dataParamsAssert(duplicateCount > 0, "用户名或账号已存在");

        Integer currentTime = DateUtils.currentDateTime();
        String newPassword = MD5Upper(password, currentTime.toString());

        UserEntity userEntity = new UserEntity();
        userEntity.setUserName(userName);
        userEntity.setName(name);
        userEntity.setAccount(account);
        userEntity.setPhone(phone == null ? "" : phone);
        userEntity.setPassword(newPassword);
        userEntity.setStatus(1);
        userEntity.setType(UserEnums.UserType.YON_HU.getCode());
        userEntity.setCreateTime(currentTime);
        R.dataParamsAssert(!userService.save(userEntity), "注册失败，请稍后重试");
    }

    @Override
    public List<SysMenuListTo> getUserMenu() {
        UserEntity userInfo = userContext.getUserInfo();

        //获取到角色的菜单信息
        List<SysUserRoleEntity> userRoleList = sysUserRoleService.list(new LambdaQueryWrapper<SysUserRoleEntity>().eq(SysUserRoleEntity::getUserId, userInfo.getId()));
        Set<Long> roleIdList = userRoleList.stream().map(SysUserRoleEntity::getRoleId).collect(Collectors.toSet());
        List<SysRoleEntity> roleList = sysRoleService.list(new LambdaQueryWrapper<SysRoleEntity>().in(SysRoleEntity::getId, roleIdList));
        List<Long> roleIdlIST = roleList.stream().map(SysRoleEntity::getId).collect(Collectors.toList());
        List<SysRoleMenuEntity> roleMenuEntityList = sysRoleMenuService.list(new LambdaQueryWrapper<SysRoleMenuEntity>().in(SysRoleMenuEntity::getRoleId, roleIdlIST));
        Set<Long> menuIdList = roleMenuEntityList.stream().map(SysRoleMenuEntity::getMenuId).collect(Collectors.toSet());
        List<SysMenuEntity> menuEntityList = sysMenuService.list(new LambdaQueryWrapper<SysMenuEntity>()
                .in(SysMenuEntity::getId, menuIdList)
                .eq(SysMenuEntity::getStatus, SysMenuEnums.SysMenuStatus.ZENG_CHANG.getCode()));

        //获取到用户类型
        LambdaQueryWrapper<SysMenuEntity> wrapper = new LambdaQueryWrapper<SysMenuEntity>().eq(SysMenuEntity::getStatus, SysMenuEnums.SysMenuStatus.ZENG_CHANG.getCode());
        if (UserEnums.UserType.YON_HU.getCode().equals(userInfo.getType())) wrapper.eq(SysMenuEntity::getMenuType, SysMenuEnums.MenuType.PU_TON.getCode());
        List<SysMenuEntity> allMenuList = sysMenuService.list(wrapper);
        menuEntityList.addAll(allMenuList);


        // 基于 menuId 去重（保留第一次出现的）
        menuEntityList = new ArrayList<>(
                menuEntityList.stream()
                        .collect(Collectors.toMap(
                                SysMenuEntity::getId,          // key = menuId
                                e -> e,                        // value = entity
                                (oldVal, newVal) -> oldVal     // 冲突时保留旧的
                        ))
                        .values()
        );

        //这里手动做一次排序
        menuEntityList.sort(
                Comparator.comparing(SysMenuEntity::getSort, Comparator.nullsLast(Integer::compareTo))
                        .reversed()
        );

        return sysMenuService.formatList(menuEntityList);
    }

    @Override
    public R appLogin(String userName, String password) {
        List<UserEntity> list = userService.list(new LambdaQueryWrapper<UserEntity>().eq(UserEntity::getUserName, userName));
        if (list.isEmpty()) {
            return R.error(402, "用户名不存在");
        }
        UserEntity userEntity = list.get(0);
        String newPassword = MD5Upper(password, userEntity.getCreateTime().toString());

        if (userEntity.getStatus() == 2) {
            return R.error(-402, "该账号已停用");
        }

        String password1 = userEntity.getPassword();
        if (!password1.equals(newPassword)) {
            return R.error(406, "密码错误");
        }


        return createLoginSession(userEntity);
    }

    /**
     * 创建登录态，记录本次登录日志，并返回前端需要的完整基础资料。
     */
    private R createLoginSession(UserEntity userEntity) {
        String token = AppJwtUtil.getToken(userEntity.getId(), userEntity.getName(), userEntity.getUserName());
        int loginTime = DateUtils.currentDateTime();
        userEntity.setLastLoginTime(loginTime);
        saveLoginRecord(userEntity, loginTime);

        HashOperations<String, Object, Object> hashOps = redisTemplate.opsForHash();
        Map<String, Object> map = new HashMap<>();
        map.put("id", userEntity.getId());
        map.put("name", userEntity.getName());
        map.put("userName", userEntity.getUserName());
        map.put("loginTime", loginTime);
        map.put("type", userEntity.getType());
        hashOps.putAll(token, map);
        redisTemplate.expire(token, Duration.ofHours(24));

        UserLoginTo to = new UserLoginTo();
        EntityUtils.copySameFields(userEntity, to);
        to.setToken(token);
        return R.ok().setData(to);
    }

    /**
     * 登录成功后的补充记录失败不应阻断正常登录。
     */
    private void saveLoginRecord(UserEntity userEntity, int loginTime) {
        try {
            HttpServletRequest request = getCurrentRequest();
            String ip = resolveClientIp(request);
            UserLoginLogEntity logEntity = new UserLoginLogEntity();
            logEntity.setUserId(userEntity.getId());
            logEntity.setLoginTime(loginTime);
            logEntity.setIp(ip);
            logEntity.setLocation(resolveLoginLocation(ip));
            String userAgent = request == null ? null : request.getHeader("User-Agent");
            logEntity.setUserAgent(limitLength(userAgent, 512));
            userLoginLogDao.insert(logEntity);
            userService.update(new LambdaUpdateWrapper<UserEntity>()
                    .eq(UserEntity::getId, userEntity.getId())
                    .set(UserEntity::getLastLoginTime, loginTime));
        } catch (Exception e) {
            log.warning("记录用户登录日志失败，userId=" + userEntity.getId() + "，原因：" + e.getMessage());
        }
    }

    private HttpServletRequest getCurrentRequest() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes)) {
            return null;
        }
        return ((ServletRequestAttributes) RequestContextHolder.getRequestAttributes()).getRequest();
    }

    private String getCurrentToken() {
        HttpServletRequest request = getCurrentRequest();
        if (request == null) return null;
        String token = request.getHeader("Token");
        return token == null || token.trim().isEmpty() ? null : token.trim();
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) return "unknown";
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = !StringUtils.isEmpty(forwarded) ? forwarded.split(",")[0].trim() : request.getHeader("X-Real-IP");
        if (StringUtils.isEmpty(ip)) ip = request.getRemoteAddr();
        if (ip == null) return "unknown";
        if ("0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip)) return "127.0.0.1";
        return limitLength(ip.trim(), 64);
    }

    private String resolveLoginLocation(String ip) {
        if (ip == null) return "未知";
        if ("127.0.0.1".equals(ip) || "localhost".equalsIgnoreCase(ip)) return "本机";
        if (ip.startsWith("10.") || ip.startsWith("192.168.") || ip.startsWith("127.")
                || ip.matches("^172\\.(1[6-9]|2\\d|3[0-1])\\..*")) {
            return "内网";
        }
        return "未知";
    }

    private String limitLength(String value, int maxLength) {
        if (value == null) return "";
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private UserEntity requireCurrentUser() {
        Long userId = userContext.getUserId();
        R.dataParamsAssert(userId == null || userId <= 0L, "未获取到当前登录用户，请重新登录");
        UserEntity user = userService.getById(userId);
        R.dataParamsAssert(user == null, "用户不存在，请重新登录");
        R.dataParamsAssert(!Integer.valueOf(1).equals(user.getStatus()), "该账号已停用");
        return user;
    }

    private UserProfileTo toProfile(UserEntity user) {
        UserProfileTo profile = new UserProfileTo();
        profile.setId(user.getId());
        profile.setAccount(user.getAccount());
        profile.setUserName(user.getUserName());
        profile.setName(user.getName());
        profile.setPhone(user.getPhone());
        profile.setEmail(user.getEmail());
        profile.setSex(user.getSex());
        profile.setBirthday(user.getBirthday());
        profile.setIntro(user.getIntro());
        profile.setHeadImage(user.getHeadImage());
        profile.setStatus(user.getStatus());
        profile.setType(user.getType());
        profile.setCreateTime(user.getCreateTime());
        profile.setLastLoginTime(user.getLastLoginTime());
        return profile;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 资料修改后同步当前线程和 Redis 中的登录信息，避免菜单、头像仍读取旧值。
     */
    private void updateLoginContext(UserEntity user) {
        String name = user.getName() == null ? "" : user.getName();
        String userName = user.getUserName() == null ? "" : user.getUserName();
        userContext.setUserInfo(name, userName, user.getId(), user.getType());
        String token = getCurrentToken();
        if (token != null) {
            HashOperations<String, Object, Object> hashOps = redisTemplate.opsForHash();
            hashOps.put(token, "name", name);
            hashOps.put(token, "userName", userName);
        }
    }

    @Override
    public UserProfileTo getProfile() {
        return toProfile(requireCurrentUser());
    }

    @Override
    public UserProfileTo updateProfile(UserProfileUpdateVo vo) {
        UserEntity user = requireCurrentUser();
        R.dataParamsAssert(vo == null, "请求参数不能为空");

        String userName = trimToNull(vo.getUserName());
        R.dataParamsAssert(StringUtils.isEmpty(userName), "用户名不能为空");
        R.dataParamsAssert(userName.length() < 2 || userName.length() > 20, "用户名长度需为 2~20 位");
        if (!userName.equals(user.getUserName())) {
            long sameNameCount = userService.count(new LambdaQueryWrapper<UserEntity>()
                    .eq(UserEntity::getUserName, userName)
                    .ne(UserEntity::getId, user.getId()));
            R.dataParamsAssert(sameNameCount > 0, "用户名已被使用");
        }

        String name = vo.getName() == null ? "" : vo.getName().trim();
        R.dataParamsAssert(name.length() > 50, "显示名称不能超过 50 个字符");

        String phone = trimToNull(vo.getPhone());
        R.dataParamsAssert(phone != null && !phone.matches("^1[3-9]\\d{9}$"), "手机号格式不正确");
        String email = trimToNull(vo.getEmail());
        R.dataParamsAssert(email != null && (email.length() > 100
                || !email.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")), "邮箱格式不正确");

        Integer sex = vo.getSex() == null ? 0 : vo.getSex();
        R.dataParamsAssert(sex < 0 || sex > 2, "性别参数不正确");

        Integer birthday = vo.getBirthday();
        if (birthday != null && birthday <= 0) birthday = null;
        int now = DateUtils.currentDateTime();
        R.dataParamsAssert(birthday != null && birthday > now, "生日不能晚于当前日期");

        String intro = vo.getIntro() == null ? "" : vo.getIntro().trim();
        R.dataParamsAssert(intro.length() > 200, "个人简介不能超过 200 个字符");

        boolean updated = userService.update(new LambdaUpdateWrapper<UserEntity>()
                .eq(UserEntity::getId, user.getId())
                .set(UserEntity::getUserName, userName)
                .set(UserEntity::getName, name)
                .set(UserEntity::getPhone, phone)
                .set(UserEntity::getEmail, email)
                .set(UserEntity::getSex, sex)
                .set(UserEntity::getBirthday, birthday)
                .set(UserEntity::getIntro, intro)
                .set(UserEntity::getUpdateTime, now));
        R.dataParamsAssert(!updated, "个人资料保存失败，请稍后重试");

        UserEntity saved = userService.getById(user.getId());
        updateLoginContext(saved);
        return toProfile(saved);
    }

    @Override
    public UserProfileTo updateAvatar(UserAvatarVo vo) {
        UserEntity user = requireCurrentUser();
        String headImage = trimToNull(vo == null ? null : vo.getHeadImage());
        R.dataParamsAssert(headImage != null && headImage.length() > 255, "头像地址长度不能超过 255 个字符");
        R.dataParamsAssert(headImage != null && !headImage.startsWith("http://") && !headImage.startsWith("https://"),
                "头像地址格式不正确");

        boolean updated = userService.update(new LambdaUpdateWrapper<UserEntity>()
                .eq(UserEntity::getId, user.getId())
                .set(UserEntity::getHeadImage, headImage)
                .set(UserEntity::getUpdateTime, DateUtils.currentDateTime()));
        R.dataParamsAssert(!updated, "头像保存失败，请稍后重试");

        UserEntity saved = userService.getById(user.getId());
        updateLoginContext(saved);
        return toProfile(saved);
    }

    @Override
    public UserStatTo getStat() {
        UserEntity user = requireCurrentUser();
        UserStatTo stat = new UserStatTo();
        stat.setTaskCount((long) taskService.count(new LambdaQueryWrapper<TaskEntity>()
                .eq(TaskEntity::getUserId, user.getId())));
        stat.setPlanCount((long) planService.count(new LambdaQueryWrapper<PlanEntity>()
                .eq(PlanEntity::getUserId, user.getId())));
        stat.setDocCount((long) documentService.count(new LambdaQueryWrapper<DocumentEntity>()
                .eq(DocumentEntity::getUserId, user.getId())
                .eq(DocumentEntity::getFileType, 1)));
        stat.setCollectCount((long) messageService.count(new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getUserId, user.getId())));
        return stat;
    }

    @Override
    public List<UserLoginLogTo> getLoginLogs() {
        UserEntity user = requireCurrentUser();
        List<UserLoginLogEntity> entities = userLoginLogDao.selectList(new LambdaQueryWrapper<UserLoginLogEntity>()
                .eq(UserLoginLogEntity::getUserId, user.getId())
                .orderByDesc(UserLoginLogEntity::getLoginTime)
                .last("LIMIT 10"));
        List<UserLoginLogTo> result = new ArrayList<>();
        for (UserLoginLogEntity entity : entities) {
            UserLoginLogTo to = new UserLoginLogTo();
            to.setId(entity.getId());
            to.setIp(entity.getIp());
            to.setLocation(entity.getLocation());
            to.setUserAgent(entity.getUserAgent());
            to.setCreateTime(entity.getLoginTime());
            result.add(to);
        }
        return result;
    }

    @Override
    public void updatePassword(UserPasswordUpdateVo vo) {
        UserEntity user = requireCurrentUser();
        R.dataParamsAssert(vo == null, "请求参数不能为空");
        R.dataParamsAssert(StringUtils.isEmpty(vo.getOldPassword()), "请输入原密码");
        R.dataParamsAssert(StringUtils.isEmpty(vo.getNewPassword()), "请输入新密码");
        R.dataParamsAssert(vo.getNewPassword().length() < 6 || vo.getNewPassword().length() > 20,
                "新密码长度需为 6~20 位");
        R.dataParamsAssert(vo.getNewPassword().equals(vo.getOldPassword()), "新密码不能与原密码相同");
        R.dataParamsAssert(user.getCreateTime() == null, "账户数据异常，无法修改密码");

        String oldPasswordHash = MD5Upper(vo.getOldPassword(), user.getCreateTime().toString());
        R.dataParamsAssert(!oldPasswordHash.equals(user.getPassword()), "原密码不正确");
        String newPasswordHash = MD5Upper(vo.getNewPassword(), user.getCreateTime().toString());
        boolean updated = userService.update(new LambdaUpdateWrapper<UserEntity>()
                .eq(UserEntity::getId, user.getId())
                .set(UserEntity::getPassword, newPasswordHash)
                .set(UserEntity::getUpdateTime, DateUtils.currentDateTime()));
        R.dataParamsAssert(!updated, "密码修改失败，请稍后重试");

        String token = getCurrentToken();
        if (token != null) redisTemplate.delete(token);
    }

    @Override
    public void delete(String[] ids) {

    }

    @Override
    public UserInfoTo getOne(Long id) {
        return UserService.super.getOne(id);
    }


    @Override
    public UserInfoTo formatOne(UserEntity entity) {
        if (entity == null) return null;
        UserInfoTo to = new UserInfoTo();
        EntityUtils.copySameFields(entity, to);
        to.setPassword(null);
        return to;
    }

    @Override
    public Wrapper<UserEntity> getListCondition(Map<String, Object> params) {
        LambdaHashMap<String, Object> lambdaHashMap = new LambdaHashMap<>(params);
        LambdaQueryWrapper<UserEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(UserEntity::getId);

        //查询 - Id
        Object id = lambdaHashMap.get(UserEntity::getId);
        wrapper.eq(!StringUtils.isEmpty(id), UserEntity::getId, id);

        //查询 - 状态
        Object status = lambdaHashMap.get(UserEntity::getStatus);
        wrapper.eq(!StringUtils.isEmpty(status), UserEntity::getStatus, status);

        Object userName = lambdaHashMap.get(UserEntity::getUserName);
        wrapper.like(!StringUtils.isEmpty(userName), UserEntity::getUserName, userName);

        Object name = lambdaHashMap.get(UserEntity::getName);
        wrapper.like(!StringUtils.isEmpty(name), UserEntity::getName, name);

        Object account = lambdaHashMap.get(UserEntity::getAccount);
        wrapper.like(!StringUtils.isEmpty(account), UserEntity::getAccount, account);

        Object phone = lambdaHashMap.get(UserEntity::getPhone);
        wrapper.like(!StringUtils.isEmpty(phone), UserEntity::getPhone, phone);

        Object type = lambdaHashMap.get(UserEntity::getType);
        wrapper.eq(!StringUtils.isEmpty(type), UserEntity::getType, type);

        return wrapper;
    }

    @Override
    public List<UserListTo> formatList(List<UserEntity> list) {
        //这里查一次用户的角色
        Set<Long> userIdList = list.stream().map(UserEntity::getId).collect(Collectors.toSet());

        List<SysUserRoleEntity> userRoleList = sysUserRoleService.list(new LambdaQueryWrapper<SysUserRoleEntity>().in(SysUserRoleEntity::getUserId, userIdList));
        Set<Long> roleIdList = userRoleList.stream().map(SysUserRoleEntity::getRoleId).collect(Collectors.toSet());
        Map<Long, List<SysUserRoleEntity>> userIdMap = EntityUtils.resortEntityByColumnLevel2(userRoleList, SysUserRoleEntity::getUserId);


        //获取到对应的角色id映射
        List<SysRoleEntity> roleList = sysRoleService.list(new LambdaQueryWrapper<SysRoleEntity>().in(SysRoleEntity::getId, roleIdList));
        Map<Long, SysRoleEntity> roleIdMap = EntityUtils.resortEntityByColumnLevel1(roleList, SysRoleEntity::getId);

        return list.stream().map(item -> {
            UserListTo to = new UserListTo();
            EntityUtils.copySameFields(item, to);
            to.setRoleList(new ArrayList<>());

            //拿到对应的用户信息
            List<SysUserRoleEntity> userRoleEntityList = userIdMap.get(item.getId());
            if (userRoleEntityList == null) return to;
            List<SysRoleInfoTo> roleListToList = userRoleEntityList.stream().filter(b -> roleIdMap.get(b.getRoleId()) != null).map(role -> {
                SysRoleInfoTo sysRoleEntity = new SysRoleInfoTo();
                SysRoleEntity sysRole = roleIdMap.get(role.getRoleId());
                EntityUtils.copySameFields(sysRole, sysRoleEntity);
                return sysRoleEntity;
            }).collect(Collectors.toList());
            to.setRoleList(roleListToList);

            return to;
        }).collect(Collectors.toList());
    }

    @Override
    public void add(UserSaveVo userSaveVo) {

    }

    @Override
    public void update(UserUpdateVo userUpdateVo) {
        R.dataParamsAssert(userUpdateVo == null, "请求参数不能为空");
        UserEntity currentUser = requireCurrentUser();
        Long targetId = userUpdateVo.getId() == null ? currentUser.getId() : userUpdateVo.getId();
        UserEntity target = userService.getById(targetId);
        R.dataParamsAssert(target == null, "用户不存在");

        boolean self = currentUser.getId().equals(target.getId());
        boolean admin = Integer.valueOf(2).equals(currentUser.getType());
        R.dataParamsAssert(!self && !admin, "无权限修改其他用户信息");

        if (userUpdateVo.getUserName() != null) {
            String userName = trimToNull(userUpdateVo.getUserName());
            R.dataParamsAssert(StringUtils.isEmpty(userName), "用户名不能为空");
            R.dataParamsAssert(userName.length() < 2 || userName.length() > 20, "用户名长度需为 2~20 位");
            long sameNameCount = userService.count(new LambdaQueryWrapper<UserEntity>()
                    .eq(UserEntity::getUserName, userName)
                    .ne(UserEntity::getId, target.getId()));
            R.dataParamsAssert(sameNameCount > 0, "用户名已被使用");
            target.setUserName(userName);
        }
        if (admin && userUpdateVo.getAccount() != null) target.setAccount(trimToNull(userUpdateVo.getAccount()));
        if (userUpdateVo.getName() != null) {
            String name = userUpdateVo.getName().trim();
            R.dataParamsAssert(name.length() > 50, "显示名称不能超过 50 个字符");
            target.setName(name);
        }
        if (userUpdateVo.getPhone() != null) {
            String phone = trimToNull(userUpdateVo.getPhone());
            R.dataParamsAssert(phone != null && !phone.matches("^1[3-9]\\d{9}$"), "手机号格式不正确");
            target.setPhone(phone == null ? "" : phone);
        }
        if (userUpdateVo.getHeadImage() != null) {
            String headImage = trimToNull(userUpdateVo.getHeadImage());
            R.dataParamsAssert(headImage != null && (headImage.length() > 255
                    || (!headImage.startsWith("http://") && !headImage.startsWith("https://"))), "头像地址格式不正确");
            target.setHeadImage(headImage == null ? "" : headImage);
        }
        if (admin && userUpdateVo.getType() != null) {
            R.dataParamsAssert(userUpdateVo.getType() != 1 && userUpdateVo.getType() != 2, "用户类型参数不正确");
            target.setType(userUpdateVo.getType());
        }
        if (admin && userUpdateVo.getStatus() != null) {
            R.dataParamsAssert(userUpdateVo.getStatus() != 1 && userUpdateVo.getStatus() != 2, "用户状态参数不正确");
            target.setStatus(userUpdateVo.getStatus());
        }
        if (!StringUtils.isEmpty(userUpdateVo.getPassword())) {
            R.dataParamsAssert(userUpdateVo.getPassword().length() < 6 || userUpdateVo.getPassword().length() > 20,
                    "密码长度需为 6~20 位");
            R.dataParamsAssert(target.getCreateTime() == null, "账户数据异常，无法修改密码");
            target.setPassword(MD5Upper(userUpdateVo.getPassword(), target.getCreateTime().toString()));
        }
        target.setUpdateTime(DateUtils.currentDateTime());
        R.dataParamsAssert(!userService.updateById(target), "用户信息保存失败，请稍后重试");
        if (self) updateLoginContext(userService.getById(target.getId()));
    }
}

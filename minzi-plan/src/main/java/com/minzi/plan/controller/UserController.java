package com.minzi.plan.controller;
import com.minzi.common.core.model.entity.UserEntity;
import com.minzi.common.core.query.PageUtils;
import com.minzi.common.core.query.R;
import com.minzi.plan.model.to.sysMenu.SysMenuListTo;
import com.minzi.plan.model.to.task.TaskListTo;
import com.minzi.plan.model.to.user.UserListTo;
import com.minzi.plan.model.to.user.UserLoginTo;
import com.minzi.plan.model.to.user.UserProfileTo;
import com.minzi.plan.model.vo.user.UserLoginVo;
import com.minzi.plan.model.vo.user.UserAvatarVo;
import com.minzi.plan.model.vo.user.UserPasswordUpdateVo;
import com.minzi.plan.model.vo.user.UserProfileUpdateVo;
import com.minzi.plan.model.vo.user.UserRegVo;
import com.minzi.plan.model.vo.user.UserUpdateVo;
import com.minzi.plan.service.UserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;
import javax.imageio.ImageIO;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;
@RestController
@RequestMapping("/app/user")
@Tag(name = "用户管理")
public class UserController {
    private static final int WIDTH = 160;
    private static final int HEIGHT = 50;
    private static final int CODE_LEN = 4;
    @Resource
    private UserService userService;
    @Resource
    private RedisTemplate<String, Object> redisTemplate;
    @Operation(summary = "获取到用户列表")
    @GetMapping("/list")
    public R list(@RequestParam Map<String, Object> params) {
        if (StringUtils.isEmpty(params.get("page"))) {
            List<UserListTo> all = userService.all(params);
            return R.ok().setData(all);
        }
        PageUtils pageUtils = userService.queryPage(params);
        return R.ok().setData(pageUtils);
    }
    @Operation(summary = "获取到用户的菜单")
    @GetMapping("/getUserMenu")
    public R getUserMenu() {
        List<SysMenuListTo> res = userService.getUserMenu();
        return R.ok().setData(res);
    }
    @Operation(summary = "获取到用户列表")
    @GetMapping("/getUserList")
    public R getUserList() {
        List<UserEntity> list = userService.getList();
        return R.ok().setData(list);
    }
    @Operation(summary = "获取当前登录用户的个人资料")
    @GetMapping("/profile")
    public R profile() {
        UserProfileTo profile = userService.getProfile();
        return R.ok().setData(profile);
    }
    @Operation(summary = "更新当前登录用户的个人资料")
    @PostMapping("/profile/update")
    public R updateProfile(@RequestBody UserProfileUpdateVo vo) {
        UserProfileTo profile = userService.updateProfile(vo);
        return R.ok().setData(profile);
    }
    @Operation(summary = "更新当前登录用户的头像")
    @PostMapping("/avatar")
    public R updateAvatar(@RequestBody UserAvatarVo vo) {
        UserProfileTo profile = userService.updateAvatar(vo);
        return R.ok().setData(profile);
    }
    @Operation(summary = "获取当前用户的数据概览")
    @GetMapping("/stat")
    public R stat() {
        return R.ok().setData(userService.getStat());
    }
    @Operation(summary = "获取当前用户最近 10 条登录日志")
    @GetMapping("/loginLog")
    public R loginLog() {
        return R.ok().setData(userService.getLoginLogs());
    }
    @Operation(summary = "修改当前用户密码")
    @PostMapping("/updatePassword")
    public R updatePassword(@RequestBody UserPasswordUpdateVo vo) {
        userService.updatePassword(vo);
        return R.ok();
    }
    @Operation(summary = "修改用户信息")
    @PostMapping("/update")
    public R update(@RequestBody UserUpdateVo vo) {
        userService.update(vo);
        return R.ok();
    }
    @PostMapping("/reg")
    public R reg(@RequestBody UserRegVo vo) {
        userService.reg(vo);
        return R.ok();
    }
    @PostMapping("/login")
    public R login(@RequestBody UserLoginVo vo) {
        return userService.login(vo.getUserName(), vo.getPassword(), vo.getCaptchaCode(), vo.getTimeToken());
    }
    @PostMapping("/appLogin")
    public R appLogin(@RequestBody UserLoginVo vo) {
        return userService.appLogin(vo.getUserName(), vo.getPassword());
    }
    @GetMapping("/image")
    public void getCaptcha(HttpServletResponse response, HttpSession session, @RequestParam("timeToken") String timeToken) throws IOException {
        // 1. 生成随机验证码
        String code = generateCode(CODE_LEN);
        //存一次redis
        ValueOperations<String, Object> redis = redisTemplate.opsForValue();
        redis.set("timeToken_" + timeToken, code, 5, TimeUnit.MINUTES);
        // 2. 保存验证码（后续校验用）
        session.setAttribute("CAPTCHA_CODE", code);
        // 3. 创建图片
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        // 4. 背景
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        // 5. 抗锯齿
        g.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON
        );
        // 6. 干扰线
        Random random = new Random();
        for (int i = 0; i < 8; i++) {
            g.setColor(getRandomColor());
            int x1 = random.nextInt(WIDTH);
            int y1 = random.nextInt(HEIGHT);
            int x2 = random.nextInt(WIDTH);
            int y2 = random.nextInt(HEIGHT);
            g.drawLine(x1, y1, x2, y2);
        }
        // 7. 写验证码字符
        g.setFont(new Font("Arial", Font.BOLD, 32));
        for (int i = 0; i < code.length(); i++) {
            g.setColor(getRandomColor());
            int x = 20 + i * 22;
            int y = 35 + random.nextInt(5);
            g.drawString(String.valueOf(code.charAt(i)), x, y);
        }
        // 8. 干扰点
        for (int i = 0; i < 100; i++) {
            g.setColor(getRandomColor());
            int x = random.nextInt(WIDTH);
            int y = random.nextInt(HEIGHT);
            g.fillRect(x, y, 1, 1);
        }
        g.dispose();
        // 9. 输出图片
        response.setContentType("image/png");
        response.setHeader("ContentType", "image");
        response.setHeader("Cache-Control", "no-store, no-cache");
        ImageIO.write(image, "png", response.getOutputStream());
    }
    // 随机验证码
    private String generateCode(int length) {
        String chars = "QWERTYUIOPLKJHGFDSAZXCVBNM0123456789";
        Random random = new Random();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }
    // 随机颜色
    private Color getRandomColor() {
        Random random = new Random();
        return new Color(
                random.nextInt(150),
                random.nextInt(150),
                random.nextInt(150)
        );
    }
}

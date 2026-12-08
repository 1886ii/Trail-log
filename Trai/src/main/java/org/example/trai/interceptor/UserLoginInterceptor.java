package org.example.trai.interceptor;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.example.trai.annotation.ModuleAccess;
import org.example.trai.common.Common;
import org.example.trai.common.Return;
import org.example.trai.enmus.Codes;
import org.example.trai.entity.BO.UserSessionBO;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import tools.jackson.databind.ObjectMapper;

@Component
public class UserLoginInterceptor implements HandlerInterceptor {
    private static final ThreadLocal<UserSessionBO> CURRENT_USER = new ThreadLocal<>();

    public static UserSessionBO current() {
        return CURRENT_USER.get();
    }

    @Resource
    private ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        /* ① 未登录 → 401 */
        HttpSession session = request.getSession(false);
        UserSessionBO user = (session == null) ? null : (UserSessionBO) session.getAttribute(Common.USER_SESSION_KEY);
        if (user == null) return deny(response, Codes.FAIL_NORMAL);

        /* ② 禁用账号 → 403 */
        if (user.getState() != null && user.getState() == 2) {
            return deny(response, Codes.FAIL_DISABLED);
        }

        /* ③ 档位不足 → 403（无注解的基础功能全档位放行，覆盖 0 档） */
        if (handler instanceof HandlerMethod hm) {
            ModuleAccess ma = hm.getBeanType().getAnnotation(ModuleAccess.class);
            if (ma != null) {
                int access = user.getUserAccess() == null ? 0 : user.getUserAccess();
                if (access < ma.value().getLevel()) {
                    return deny(response, Codes.FAIL_FORBIDDEN);
                }
            }
        }
        CURRENT_USER.set(user);
        return true;
    }

    private boolean deny(HttpServletResponse response, Codes codes) throws Exception {
        response.setStatus(codes == Codes.FAIL_NORMAL ? 401 : 403);
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(), Return.fail(null, codes));
        return false;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        CURRENT_USER.remove();
    }
}

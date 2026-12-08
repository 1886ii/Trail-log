package org.example.trai.annotation;


import org.example.trai.enmus.UserAccessTier;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 标在用户端 Controller 类上：声明该子模块所需的最低权限类别 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ModuleAccess {
    UserAccessTier value();
}

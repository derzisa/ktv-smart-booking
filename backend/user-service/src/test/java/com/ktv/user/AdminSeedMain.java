package com.ktv.user;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;

/**
 * 一次性种子：插入初始总部管理员（幂等，已存在则跳过）。
 * 不进 mvn test，手动执行：IDE 右键 Run 'AdminSeedMain.main()'。
 * 环境变量：MYSQL_PASSWORD（必填）、ADMIN_SEED_PASSWORD（必填，明文密码由你当次指定）。
 * 密码不打印、不入库日志。
 */
public class AdminSeedMain {

    private static final String URL =
            "jdbc:mysql://127.0.0.1:3306/ktv_user_db?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true";
    private static final String DB_USER = "root";
    private static final String PHONE = "18800000000";

    public static void main(String[] args) throws Exception {
        String dbPassword = requireEnv("MYSQL_PASSWORD");
        String adminPassword = requireEnv("ADMIN_SEED_PASSWORD");

        try (Connection conn = DriverManager.getConnection(URL, DB_USER, dbPassword)) {
            try (PreparedStatement check = conn.prepareStatement(
                    "SELECT id FROM staff_account WHERE phone = ?")) {
                check.setString(1, PHONE);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next()) {
                        System.out.println("[seed] admin 已存在，跳过");
                        return;
                    }
                }
            }
            try (PreparedStatement insert = conn.prepareStatement(
                    "INSERT INTO staff_account (id, phone, password, name, role, store_id, status) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                insert.setLong(1, 1L);
                insert.setString(2, PHONE);
                insert.setString(3, new BCryptPasswordEncoder().encode(adminPassword));
                insert.setString(4, "超级管理员");
                insert.setInt(5, 1);
                insert.setNull(6, Types.BIGINT);
                insert.setString(7, "ACTIVE");
                insert.executeUpdate();
            }
            System.out.println("[seed] admin 已插入");
        }
    }

    private static String requireEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("缺少环境变量 " + name);
        }
        return value;
    }
}

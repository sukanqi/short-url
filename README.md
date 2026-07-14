# Short URL Service

高可用短链转换服务，基于 Spring Boot + MyBatis + MySQL + Redis 构建。

## 功能

- 长链转短链（雪花算法 + Base62 编码，7 位短码）
- GET /{code} 302 重定向到原链接
- 访问次数统计
- 过期自动清理

## 技术亮点

- **二级缓存**: Redis + Caffeine，减少查询延迟
- **缓存穿透防护**: 布隆过滤器拦截不存在短链
- **缓存雪崩防护**: SETNX 互斥锁重建缓存
- **短链冲突处理**: 碰撞检测 + ID 自增重试

## API

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | /api/shorten | 生成短链（请求体: {longUrl, expireSeconds?}）|
| GET  | /{code} | 302 跳转原链接 |

## 启动

1. 创建 MySQL 数据库并执行建表 SQL（见 UrlMappingMapper.xml 注释）
2. 修改 application.yml 中的数据库和 Redis 配置
3. 运行 ShortUrlApplication.java

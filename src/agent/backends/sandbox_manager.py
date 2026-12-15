"""
沙箱生命周期管理（Harness 五态模型）

五态流转：
┌─────────┐    认领     ┌─────────┐    持久化    ┌────────────┐
│  预热池  │ ──────────→ │  已认领  │ ──────────→ │ MongoDB缓存 │
│ (WARM)  │             │ (CLAIMED)│             │  (CACHED)  │
└─────────┘             └─────────┘             └────────────┘
     ↑                       │
     │ 补充预热               │ 故障/超时
     │                       ↓
┌─────────┐             ┌─────────┐
│  新建    │ ←────────── │  销毁    │
│ (CREATE)│   预热池空    │(DESTROY)│
└─────────┘             └─────────┘

设计要点：
- 预热池保持 N 个空闲容器，认领时 < 100ms
- MongoDB 持久化 user→container 映射，服务重启不丢失
- 健康检查 + 自动重建故障容器
- 超时回收闲置沙箱（默认 30 分钟）
"""
import os
import time
import threading
import uuid
from typing import Dict, Optional
from datetime import datetime, timedelta

from .custom_opensandbox import CustomOpenSandbox
from .sandbox_setup import (
    SANDBOX_SECURITY_PROFILE,
    SandboxConfig,
    create_secure_sandbox,
)
from ..config import SANDBOX_IDLE_TIMEOUT_MINUTES, SANDBOX_WARM_POOL_SIZE
from ..log_utils import sandbox_logger
from ..observability import measured


def _env_int(name: str, default: int, minimum: int = 1) -> int:
    """读取整数环境变量，非法值回退默认值。"""
    try:
        return max(minimum, int(os.getenv(name, str(default))))
    except (TypeError, ValueError):
        return default


# 预热池命中时，MongoDB 缓存查询只是“尽力恢复旧容器”。限制在 30ms 内，
# 保证认领路径不被不可用的 MongoDB 拖到数秒；没有预热容器时才允许多等一会儿。
WARM_CLAIM_RESTORE_TIMEOUT_MS = _env_int("SANDBOX_WARM_CLAIM_MONGO_TIMEOUT_MS", 30, 10)
RESTORE_TIMEOUT_MS = _env_int("SANDBOX_RESTORE_MONGO_TIMEOUT_MS", 1500, 100)
PERSIST_TIMEOUT_MS = _env_int("SANDBOX_PERSIST_MONGO_TIMEOUT_MS", 1500, 100)

# MongoDB 客户端复用：每次认领都新建 MongoClient 会额外付出拓扑发现/连接
# 建立的固定开销，足以把 <100ms 的认领预算吃掉。按超时档位缓存客户端，
# 既能保持短超时（Mongo 不可用时快速失败），又避免热路径重复建连。
_mongo_clients: dict[tuple[str, str, int], object] = {}
_mongo_clients_lock = threading.Lock()


def _mongo_client(timeout_ms: int):
    from pymongo import MongoClient

    uri = os.getenv("MONGODB_URI", "mongodb://localhost:27017")
    key = (uri, os.getenv("MONGODB_DB_NAME", "erp_agent"), timeout_ms)
    with _mongo_clients_lock:
        client = _mongo_clients.get(key)
        if client is None:
            client = MongoClient(
                uri,
                serverSelectionTimeoutMS=timeout_ms,
                connectTimeoutMS=timeout_ms,
                socketTimeoutMS=timeout_ms,
                maxPoolSize=4,
            )
            _mongo_clients[key] = client
        return client


def reset_mongo_clients() -> None:
    """关闭并清空缓存客户端（测试与配置热更新使用）。"""
    with _mongo_clients_lock:
        clients = list(_mongo_clients.values())
        _mongo_clients.clear()
    for client in clients:
        try:
            client.close()
        except Exception:
            pass


# ============================================================
# 沙箱状态枚举
# ============================================================

class SandboxState:
    WARM = "warm"           # 预热池中的空闲容器
    CLAIMED = "claimed"     # 已分配给用户
    CACHED = "cached"       # 已持久化到 MongoDB
    CREATING = "creating"   # 正在创建中
    DESTROYED = "destroyed" # 已销毁


# ============================================================
# 沙箱元数据
# ============================================================

class SandboxEntry:
    """沙箱条目（跟踪容器的完整生命周期）"""

    def __init__(
        self,
        sandbox: CustomOpenSandbox,
        user_id: str = "",
        state: str = SandboxState.WARM,
        security_profile: str = SANDBOX_SECURITY_PROFILE,
    ):
        self.sandbox = sandbox
        self.user_id = user_id
        self.state = state
        self.security_profile = security_profile
        self.created_at = datetime.now()
        self.claimed_at: Optional[datetime] = None
        self.last_active_at = datetime.now()
        self.active_runs = 0

    def touch(self):
        """更新活跃时间"""
        self.last_active_at = datetime.now()

    @property
    def container_name(self) -> str:
        return self.sandbox.container_name

    @property
    def container_id(self) -> str:
        return self.sandbox.container_id

    def is_healthy(self) -> bool:
        """检查容器是否健康"""
        return self.sandbox.ping()

    def to_dict(self) -> dict:
        """序列化为字典（用于 MongoDB 存储）"""
        return {
            "container_name": self.container_name,
            "container_id": self.container_id,
            "user_id": self.user_id,
            "state": self.state,
            "created_at": self.created_at.isoformat(),
            "claimed_at": self.claimed_at.isoformat() if self.claimed_at else None,
            "last_active_at": self.last_active_at.isoformat(),
            "active_runs": self.active_runs,
            "security_profile": self.security_profile,
        }


# ============================================================
# 沙箱生命周期管理器
# ============================================================

class SandboxManager:
    """
    沙箱生命周期管理器（Harness 五态模型）

    核心职责：
    1. 预热池管理：保持 N 个空闲容器随时可用
    2. 认领机制：用户请求时从预热池快速分配
    3. MongoDB 缓存：持久化 user→container 映射
    4. 自动新建：预热池空时按需创建
    5. 超时回收 + 故障自动重建
    """

    _instance: Optional['SandboxManager'] = None

    def __new__(cls):
        if cls._instance is None:
            cls._instance = super().__new__(cls)
            cls._instance._initialized = False
        return cls._instance

    def __init__(
        self,
        warm_pool_size: Optional[int] = None,
        idle_timeout_minutes: Optional[int] = None,
    ):
        if self._initialized:
            return
        self._initialized = True

        # --- 核心状态 ---
        self._entries: Dict[str, SandboxEntry] = {}   # container_name → entry
        self._user_map: Dict[str, str] = {}           # user_id → container_name
        self._warm_creating = 0                        # 避免并发补池超量创建

        # --- 配置 ---
        self._warm_pool_size = (
            SANDBOX_WARM_POOL_SIZE if warm_pool_size is None else warm_pool_size
        )
        effective_idle_timeout = (
            SANDBOX_IDLE_TIMEOUT_MINUTES
            if idle_timeout_minutes is None
            else idle_timeout_minutes
        )
        self._idle_timeout = timedelta(minutes=effective_idle_timeout)
        self._lock = threading.Lock()
        # 缓存查询失败后的退避时间。MongoDB 不可用时不要每个请求都去等超时，
        # 否则热路径会被反复拖慢；30 秒后重试。
        self._cache_retry_at = 0.0
        self._cache_retry_seconds = _env_int("SANDBOX_CACHE_RETRY_SECONDS", 30, 1)
        # 进程重启后，上一个进程留下的 warm 容器不在新进程的 _entries 中；
        # 只回收一次，避免每次补池都重复扫描 Docker。
        self._orphans_reaped = False

        sandbox_logger.info(
            f"SandboxManager initialized (warm_pool={self._warm_pool_size}, "
            f"idle_timeout={effective_idle_timeout}min)"
        )

    # ============================================================
    # 预热池管理
    # ============================================================

    def _reap_orphan_warm_containers(self) -> None:
        """回收上一个进程遗留的 warm 容器，避免重启后容器/卷越积越多。

        只处理名称前缀为 ``erp-sandbox-warm-`` 的容器，并保护：
        - 当前进程已登记的容器；
        - MongoDB ``sandbox_cache`` 中仍绑定用户的容器。

        MongoDB 不可用时直接跳过（fail-safe），不会误删正在恢复的用户沙箱。
        """
        if self._orphans_reaped:
            return
        self._orphans_reaped = True
        client = None
        docker_client = None
        try:
            client = _mongo_client(RESTORE_TIMEOUT_MS)
            db_name = os.getenv("MONGODB_DB_NAME", "erp_agent")
            protected = set(self._entries)
            protected.update(self._user_map.values())
            protected.update(
                doc.get("container_name", "")
                for doc in client[db_name].sandbox_cache.find(
                    {}, {"container_name": 1}
                )
                if doc.get("container_name")
            )

            import docker

            docker_client = docker.from_env(timeout=5)
            removed = 0
            for container in docker_client.containers.list():
                name = container.name
                if not name.startswith("erp-sandbox-warm-"):
                    continue
                if name in protected:
                    continue
                try:
                    container.remove(force=True)
                    for volume_name in (
                        f"erp-ws-{name}"[:63],
                        f"erp-skills-{name}"[:63],
                    ):
                        try:
                            docker_client.volumes.get(volume_name).remove(force=True)
                        except Exception:
                            pass
                    removed += 1
                except Exception as exc:
                    sandbox_logger.debug(
                        f"Failed to reap orphan warm container {name}: {exc}"
                    )
            if removed:
                sandbox_logger.info(
                    f"Reaped {removed} orphan warm sandbox container(s)"
                )
        except Exception as exc:
            sandbox_logger.debug(f"Warm orphan reap skipped: {exc}")
        finally:
            if docker_client is not None:
                try:
                    docker_client.close()
                except Exception:
                    pass

    def ensure_warm_pool(self):
        """确保预热池中有足够的空闲容器"""
        with self._lock:
            warm_count = sum(
                1 for e in self._entries.values()
                if e.state == SandboxState.WARM
            )

            needed = self._warm_pool_size - warm_count - self._warm_creating
            if needed <= 0:
                return
            self._warm_creating += needed

            sandbox_logger.info(f"Warm pool refill: need {needed} more containers")

        # 只在确实要补池时回收旧进程遗留的 warm 容器；测试或 size=0 时
        # 不触碰 Docker，避免单元测试误删正在运行的服务端预热容器。
        if needed > 0:
            self._reap_orphan_warm_containers()

        # 在锁外创建容器（避免长时间持有锁）
        for i in range(needed):
            try:
                entry = self._create_warm_container()
                with self._lock:
                    self._entries[entry.container_name] = entry
                sandbox_logger.info(
                    f"Warm pool container created: {entry.container_name}"
                )
            except Exception as e:
                sandbox_logger.error(f"Failed to create warm pool container: {e}")
            finally:
                with self._lock:
                    self._warm_creating = max(0, self._warm_creating - 1)

    def _create_warm_container(self) -> SandboxEntry:
        """创建一个预热容器"""
        # 生成唯一容器名
        name = f"erp-sandbox-warm-{uuid.uuid4().hex[:12]}"

        # python:3.11-slim 已带 Python；图表和 Skill 依赖按需安装到
        # /workspace/python-packages，预热阶段不做耗时网络安装。
        config = SandboxConfig(name=name, runtimes=[])
        sandbox = create_secure_sandbox(config)
        entry = SandboxEntry(sandbox=sandbox, state=SandboxState.CREATING)
        sandbox.execute(
            "mkdir -p /workspace /workspace/data /workspace/analysis "
            "/workspace/output /skills"
        )
        entry.state = SandboxState.WARM

        return entry

    # ============================================================
    # 认领机制（用户请求沙箱）
    # ============================================================

    def get_sandbox(self, user_id: str) -> CustomOpenSandbox:
        """
        获取用户的沙箱实例

        优先级：
        1. 已有且健康 → 直接返回
        2. MongoDB 有缓存且健康 → 恢复
        3. 预热池有空闲 → 认领
        4. 新建容器
        """
        with self._lock:
            # 1. 检查用户是否已有沙箱
            container_name = self._user_map.get(user_id)
            if container_name and container_name in self._entries:
                entry = self._entries[container_name]
                if entry.is_healthy():
                    entry.touch()
                    sandbox_logger.debug(f"Returning existing sandbox for {user_id}")
                    return entry.sandbox
                else:
                    # 容器故障，清理并重建
                    sandbox_logger.warning(
                        f"Sandbox unhealthy for {user_id}, will rebuild"
                    )
                    self._remove_entry(entry)

        # 2. 服务重启后优先恢复已有容器，避免先认领预热容器导致旧容器孤儿化。
        #    有预热容器可认领时，缓存查询只给很短的预算：MongoDB 不可用不能
        #    把“认领 <100ms”拖成数秒。没有预热容器时多等一会儿，避免无谓重建。
        has_warm = self._has_warm_entry()
        restore_budget = (
            WARM_CLAIM_RESTORE_TIMEOUT_MS if has_warm else RESTORE_TIMEOUT_MS
        )
        restored = None
        if time.monotonic() >= self._cache_retry_at:
            restored = self._restore_from_mongodb(user_id, timeout_ms=restore_budget)
        if restored:
            return restored

        # 3. 尝试从预热池认领
        claimed = self._claim_from_warm_pool(user_id)
        if claimed:
            return claimed

        # 4. 新建容器
        sandbox_logger.info(f"No warm/cached sandbox for {user_id}, creating new")
        return self._create_for_user(user_id)

    def _has_warm_entry(self) -> bool:
        """快速判断预热池里是否有可认领的容器（不做 Docker 健康探测）。"""
        with self._lock:
            return any(e.state == SandboxState.WARM for e in self._entries.values())

    @measured('sandbox.claim_attempt')
    def _claim_from_warm_pool(self, user_id: str) -> Optional[CustomOpenSandbox]:
        """从预热池中认领一个空闲容器。

        认领路径只做内存状态切换和一次健康探测；MongoDB 缓存写入放到后台
        线程，避免数据库抖动把认领耗时从毫秒级拖到秒级。
        """
        started = time.perf_counter()
        with self._lock:
            for entry in self._entries.values():
                if entry.state == SandboxState.WARM and entry.is_healthy():
                    # 认领！
                    entry.user_id = user_id
                    entry.state = SandboxState.CLAIMED
                    entry.claimed_at = datetime.now()
                    entry.touch()
                    self._user_map[user_id] = entry.container_name

                    sandbox_logger.info(
                        f"Claimed warm sandbox {entry.container_name} for {user_id}"
                    )

                    # 异步持久化到 MongoDB；失败只影响重启恢复，不影响本次认领。
                    self._schedule_persist(entry)

                    # 补充预热池
                    threading.Thread(
                        target=self.ensure_warm_pool,
                        daemon=True,
                    ).start()

                    elapsed_ms = (time.perf_counter() - started) * 1000
                    sandbox_logger.info(
                        f"Warm sandbox claim completed in {elapsed_ms:.1f}ms "
                        f"(target <100ms)"
                    )
                    return entry.sandbox

        return None

    @measured('sandbox.create')
    def _create_for_user(self, user_id: str) -> CustomOpenSandbox:
        """为用户创建新容器"""
        # 正常 Web 链路由 AgentLoader 串行创建；这里仍做二次检查，防止其他调用方
        # 并发进入 Manager 时各自创建并覆盖同一 user_id 的映射。
        with self._lock:
            current_name = self._user_map.get(user_id)
            current = self._entries.get(current_name) if current_name else None
            if current is not None and current.is_healthy():
                current.touch()
                return current.sandbox

        safe_user_id = "".join(c if c.isalnum() else "_" for c in user_id)
        name = f"erp-sandbox-{safe_user_id}-{uuid.uuid4().hex[:12]}"

        config = SandboxConfig(name=name, runtimes=[])
        sandbox = create_secure_sandbox(config)
        entry = SandboxEntry(
            sandbox=sandbox,
            user_id=user_id,
            state=SandboxState.CREATING,
        )
        sandbox.execute(
            "mkdir -p /workspace /workspace/data /workspace/analysis "
            "/workspace/output /skills"
        )
        entry.state = SandboxState.CLAIMED
        entry.claimed_at = datetime.now()

        raced_entry = None
        with self._lock:
            current_name = self._user_map.get(user_id)
            current = self._entries.get(current_name) if current_name else None
            if current is not None and current.is_healthy():
                current.touch()
                raced_entry = current
            else:
                self._entries[name] = entry
                self._user_map[user_id] = name

        if raced_entry is not None:
            # 有并发调用已经抢先成功，锁外清理自己刚创建的多余容器。
            try:
                sandbox.destroy_container()
            except Exception:
                pass
            return raced_entry.sandbox

        self._schedule_persist(entry)
        sandbox_logger.info(f"New sandbox created for {user_id}: {name}")
        return sandbox

    # ============================================================
    # MongoDB 缓存（持久化 user→container 映射）
    # ============================================================

    def _schedule_persist(self, entry: SandboxEntry) -> None:
        """把 user→container 映射写入 MongoDB 放到后台，避免阻塞认领。"""
        threading.Thread(
            target=self._persist_to_mongodb,
            args=(entry,),
            daemon=True,
            name=f"sandbox-persist-{entry.container_name}"[:60],
        ).start()

    def _persist_to_mongodb(self, entry: SandboxEntry):
        """将沙箱映射持久化到 MongoDB（在后台线程中执行）。"""
        with self._lock:
            if (
                self._entries.get(entry.container_name) is not entry
                or entry.state == SandboxState.DESTROYED
            ):
                return
        try:
            client = _mongo_client(PERSIST_TIMEOUT_MS)
            db_name = os.getenv("MONGODB_DB_NAME", "erp_agent")
            db = client[db_name]
            db.sandbox_cache.update_one(
                {"user_id": entry.user_id},
                {"$set": entry.to_dict()},
                upsert=True,
            )
            with self._lock:
                if (
                    self._entries.get(entry.container_name) is entry
                    and entry.state != SandboxState.DESTROYED
                ):
                    entry.state = SandboxState.CACHED
            sandbox_logger.debug(f"Persisted sandbox cache for {entry.user_id}")
        except Exception as e:
            sandbox_logger.warning(f"Failed to persist sandbox cache: {e}")

    def _restore_from_mongodb(
        self, user_id: str, timeout_ms: int = RESTORE_TIMEOUT_MS
    ) -> Optional[CustomOpenSandbox]:
        """从 MongoDB 恢复沙箱映射（缓存查询，短超时，失败即继续认领）。"""
        try:
            import docker
            client = _mongo_client(timeout_ms)
            db_name = os.getenv("MONGODB_DB_NAME", "erp_agent")
            db = client[db_name]

            doc = db.sandbox_cache.find_one({"user_id": user_id})
            self._cache_retry_at = 0.0

            if not doc:
                return None

            if doc.get("security_profile") != SANDBOX_SECURITY_PROFILE:
                sandbox_logger.info(
                    "Cached sandbox security profile changed; rebuilding container"
                )
                self._cleanup_mongodb_cache(user_id)
                return None

            container_name = doc.get("container_name", "")
            sandbox_logger.info(
                f"Found cached sandbox mapping: {user_id} -> {container_name}"
            )

            # 尝试连接已有容器
            docker_client = docker.from_env()
            try:
                container = docker_client.containers.get(container_name)
                if container.status == "running":
                    sandbox = CustomOpenSandbox(container_name=container_name)
                    entry = SandboxEntry(
                        sandbox=sandbox,
                        user_id=user_id,
                        state=SandboxState.CACHED,
                    )
                    entry.claimed_at = datetime.now()

                    with self._lock:
                        self._entries[container_name] = entry
                        self._user_map[user_id] = container_name

                    sandbox_logger.info(
                        f"Restored sandbox from MongoDB cache: {container_name}"
                    )
                    return sandbox
                else:
                    # 容器已停止，清理缓存
                    sandbox_logger.info(
                        f"Cached container not running ({container.status}), cleaning cache"
                    )
                    self._cleanup_mongodb_cache(user_id)
            except docker.errors.NotFound:
                sandbox_logger.info(
                    f"Cached container not found, cleaning cache"
                )
                self._cleanup_mongodb_cache(user_id)
            finally:
                docker_client.close()

        except Exception as e:
            self._cache_retry_at = time.monotonic() + self._cache_retry_seconds
            sandbox_logger.debug(f"Sandbox cache restore skipped: {e}")

        return None

    def _cleanup_mongodb_cache(self, user_id: str, timeout_ms: int = 500):
        """清理 MongoDB 中的无效缓存"""
        try:
            client = _mongo_client(timeout_ms)
            db_name = os.getenv("MONGODB_DB_NAME", "erp_agent")
            db = client[db_name]
            db.sandbox_cache.delete_one({"user_id": user_id})
        except Exception as e:
            sandbox_logger.warning(f"Failed to cleanup MongoDB cache: {e}")

    # ============================================================
    # 重建 / 销毁
    # ============================================================

    def rebuild(self, user_id: str = "default_user") -> CustomOpenSandbox:
        """重建用户沙箱（故障恢复）"""
        active_runs = 0
        with self._lock:
            container_name = self._user_map.get(user_id)
            if container_name and container_name in self._entries:
                entry = self._entries[container_name]
                active_runs = entry.active_runs
                self._remove_entry(entry)

        sandbox = self._create_for_user(user_id)
        if active_runs:
            with self._lock:
                replacement = self._entries.get(self._user_map.get(user_id, ""))
                if replacement is not None:
                    replacement.active_runs = active_runs
        return sandbox

    def destroy_user_sandbox(self, user_id: str):
        """销毁用户沙箱"""
        with self._lock:
            container_name = self._user_map.pop(user_id, None)
            if container_name and container_name in self._entries:
                entry = self._entries[container_name]
                self._remove_entry(entry)
                self._cleanup_mongodb_cache(user_id)
                sandbox_logger.info(f"Sandbox destroyed for user: {user_id}")

    def destroy_all(self):
        """销毁所有沙箱"""
        with self._lock:
            for entry in list(self._entries.values()):
                try:
                    entry.sandbox.destroy_container()
                except Exception:
                    pass
            self._entries.clear()
            self._user_map.clear()
        sandbox_logger.info("All sandboxes destroyed")

    # ============================================================
    # 超时回收
    # ============================================================

    def cleanup_idle_sandboxes(self):
        """回收超时的空闲沙箱"""
        now = datetime.now()
        with self._lock:
            for entry in list(self._entries.values()):
                if entry.state in (SandboxState.CLAIMED, SandboxState.CACHED):
                    if entry.active_runs > 0:
                        continue
                    idle_time = now - entry.last_active_at
                    if idle_time > self._idle_timeout:
                        sandbox_logger.info(
                            f"Reclaiming idle sandbox: {entry.container_name} "
                            f"(idle {idle_time.total_seconds()/60:.0f}min)"
                        )
                        user_id = entry.user_id
                        self._remove_entry(entry)
                        if user_id:
                            self._user_map.pop(user_id, None)
                            self._cleanup_mongodb_cache(user_id)

    # ============================================================
    # 健康检查
    # ============================================================

    def get_active_container(self, user_id: str = "default_user") -> Optional[str]:
        """获取用户当前活跃的容器ID（供健康检查中间件使用）"""
        with self._lock:
            container_name = self._user_map.get(user_id)
            if container_name and container_name in self._entries:
                entry = self._entries[container_name]
                if entry.is_healthy():
                    return entry.container_id
        return None

    def touch(self, user_id: str) -> None:
        """记录某个用户沙箱仍在被使用，供健康检查链路调用。"""
        with self._lock:
            container_name = self._user_map.get(user_id)
            entry = self._entries.get(container_name) if container_name else None
            if entry is not None:
                entry.touch()

    def acquire_lease(self, user_id: str) -> bool:
        """标记正在运行的 Agent 流，防止超时回收误删工作中的容器。"""
        with self._lock:
            container_name = self._user_map.get(user_id)
            entry = self._entries.get(container_name) if container_name else None
            if entry is None:
                return False
            entry.active_runs += 1
            entry.touch()
            return True

    def release_lease(self, user_id: str) -> None:
        """释放运行租约；异常清理路径也不会让计数变为负数。"""
        with self._lock:
            container_name = self._user_map.get(user_id)
            entry = self._entries.get(container_name) if container_name else None
            if entry is not None:
                entry.active_runs = max(0, entry.active_runs - 1)
                entry.touch()

    def health_check_all(self):
        """检查所有沙箱健康状态"""
        with self._lock:
            unhealthy = []
            for name, entry in self._entries.items():
                if not entry.is_healthy():
                    unhealthy.append(entry)

        # 在锁外重建故障容器
        for entry in unhealthy:
            sandbox_logger.warning(
                f"Unhealthy sandbox detected: {entry.container_name} "
                f"(user={entry.user_id})"
            )
            if entry.user_id:
                self.rebuild(entry.user_id)

    # ============================================================
    # 内部工具
    # ============================================================

    def _remove_entry(self, entry: SandboxEntry):
        """移除并销毁一个条目（必须在锁内调用）"""
        try:
            entry.sandbox.destroy_container()
        except Exception:
            pass
        entry.state = SandboxState.DESTROYED
        self._entries.pop(entry.container_name, None)
        if entry.user_id:
            self._user_map.pop(entry.user_id, None)


# ============================================================
# 全局单例
# ============================================================

sandbox_manager = SandboxManager()

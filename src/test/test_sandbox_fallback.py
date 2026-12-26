"""SANDBOX_ALLOW_LOCAL_FALLBACK=false 时，Docker 不可用不得在宿主机执行。"""
import os
import subprocess
import unittest
from unittest.mock import patch

from src.agent.backends.sandbox_factory import select_execution_backend
from src.agent.backends.sandbox_status import reset_for_tests, snapshot
from src.agent.backends.unavailable_sandbox import UnavailableSandboxBackend


class SandboxFallbackTests(unittest.TestCase):
    def tearDown(self):
        reset_for_tests()

    def test_basic_unhardened_fallback_is_opt_in_only(self):
        from src.agent.backends.sandbox_setup import SandboxConfig

        os.environ.pop("SANDBOX_ALLOW_BASIC_FALLBACK", None)
        self.assertFalse(SandboxConfig().allow_basic_fallback)
        with patch.dict(os.environ, {"SANDBOX_ALLOW_BASIC_FALLBACK": "1"}):
            self.assertTrue(SandboxConfig().allow_basic_fallback)

    def test_secure_creation_failure_refuses_unhardened_container(self):
        import docker
        from types import SimpleNamespace
        from src.agent.backends import sandbox_setup

        class Containers:
            def get(self, _name):
                raise docker.errors.NotFound("missing")

            def run(self, **_kwargs):
                raise RuntimeError("seccomp profile rejected")

        fake_client = SimpleNamespace(containers=Containers(), close=lambda: None)
        with patch.dict(os.environ, {"SANDBOX_ALLOW_BASIC_FALLBACK": "0"}):
            with patch.object(sandbox_setup.docker, "from_env", return_value=fake_client):
                with self.assertRaises(RuntimeError) as caught:
                    sandbox_setup.create_secure_sandbox(
                        sandbox_setup.SandboxConfig(name="fail-closed-probe", use_seccomp=False)
                    )
        self.assertIn("拒绝降级", str(caught.exception))

    def test_disabled_fallback_errors_without_host_execution(self):
        reset_for_tests()

        def blocked(*args, **kwargs):
            raise AssertionError(f"host execution attempted: {args!r} {kwargs!r}")

        with patch.dict(
            os.environ,
            {"SANDBOX_BACKEND": "docker", "SANDBOX_ALLOW_LOCAL_FALLBACK": "false"},
        ):
            with patch(
                "src.agent.backends.sandbox_factory._try_docker_backend",
                side_effect=RuntimeError("docker daemon down"),
            ):
                with patch.object(subprocess, "Popen", blocked), patch.object(
                    subprocess, "run", blocked
                ), patch("os.system", blocked):
                    backend, managed, manager = select_execution_backend("user-no-docker")
                    result = backend.execute("echo HOST_LEAK")
                    status = snapshot()

        self.assertFalse(managed)
        self.assertIsNone(manager)
        self.assertIsInstance(backend, UnavailableSandboxBackend)
        self.assertNotEqual(result.exit_code, 0)
        self.assertNotIn("HOST_LEAK", result.output)
        self.assertIn("宿主机", result.output)
        self.assertEqual(status["status"], "error")
        self.assertFalse(status["local_fallback"])

    def test_explicit_fallback_uses_local_shell_class_but_health_marks_degraded(self):
        reset_for_tests()

        class Marker:
            def __init__(self, **kwargs):
                self.kwargs = kwargs

        with patch.dict(
            os.environ,
            {"SANDBOX_BACKEND": "docker", "SANDBOX_ALLOW_LOCAL_FALLBACK": "true"},
        ):
            with patch(
                "src.agent.backends.sandbox_factory._try_docker_backend",
                side_effect=RuntimeError("docker daemon down"),
            ):
                with patch("deepagents.backends.LocalShellBackend", Marker):
                    backend, managed, _manager = select_execution_backend("user-dev")
                    status = snapshot()
        self.assertFalse(managed)
        self.assertIsInstance(backend, Marker)
        self.assertTrue(backend.kwargs.get("virtual_mode"))
        self.assertEqual(status["status"], "degraded")
        self.assertTrue(status["local_fallback"])
        self.assertEqual(status["mode"], "local_fallback")


if __name__ == "__main__":
    unittest.main()

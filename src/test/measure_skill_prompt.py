"""Compare skill prompt characters against the pre-change Git baseline (not tokens)."""
import ast
import json
import logging
import os
import subprocess
from pathlib import Path

from src.agent.progressive_skills import SkillCatalog


def _baseline_source(root: Path) -> str:
    """读取渐进披露改造前的 main_agent.py。

    优先使用显式分支/环境变量；历史分支被清理时回退到引入渐进披露的
    提交的父提交（b168d51^），保证度量脚本仍可复现。
    """
    refs = [
        os.getenv("SKILLS_BASELINE_REF", "").strip(),
        "baseline/pre-progressive-skills-20261009",
        "b168d51^",
    ]
    errors = []
    for ref in refs:
        if not ref:
            continue
        try:
            return subprocess.check_output(
                ["git", "show", f"{ref}:src/agent/main_agent.py"],
                cwd=root,
                text=True,
                encoding="utf-8",
                stderr=subprocess.PIPE,
            )
        except subprocess.CalledProcessError as exc:
            errors.append(f"{ref}: {exc.stderr.strip()[:120]}")
    raise SystemExit(
        "找不到渐进披露改造前的 main_agent.py；请设置 SKILLS_BASELINE_REF。"
        f" 尝试过: {errors}"
    )


def main():
    root = Path(__file__).resolve().parents[2]
    source = _baseline_source(root)
    function = next(node for node in ast.parse(source).body
                    if isinstance(node, ast.FunctionDef) and node.name == "_load_skills_prompt")
    namespace = {"Path": Path, "agent_logger": logging.getLogger(__name__)}
    exec(compile(ast.Module(body=[function], type_ignores=[]), "baseline", "exec"), namespace)
    skills = root / "src/skills"
    before = namespace["_load_skills_prompt"](skills)
    catalog = SkillCatalog(skills)
    after = catalog.index()
    print(json.dumps({
        "builtin_skills": len(catalog.entries()[0]),
        "before_characters": len(before), "after_characters": len(after),
        "reduction_percent": round((1-len(after)/len(before))*100, 2) if before else None,
        "scope": "skill system-prompt segment only; excludes tool schemas and subsequent reads; not token/cost measurement",
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()

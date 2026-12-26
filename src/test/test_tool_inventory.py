"""固定工具清单数量，防止后续改动悄悄破坏简历/README 的口径。

这些是静态清单断言，不连接 MCP 进程、不调用模型，也不执行 ERP。
"""
import asyncio
import unittest
from pathlib import Path

from src.agent.mcp_tools_bean import WRITE_TOOLS
from src.agent.progressive_skills import SkillCatalog
from src.mcp_server.server_main import mcp


class ToolInventoryTests(unittest.TestCase):
    def test_mcp_categories_sum_to_23(self):
        tools = asyncio.run(mcp.list_tools())
        names = [tool.name for tool in tools]
        self.assertEqual(len(names), 23)
        self.assertEqual(len([n for n in names if n.startswith("supplier_")]), 5)
        self.assertEqual(len([n for n in names if n.startswith("part_")]), 5)
        self.assertEqual(len([n for n in names if n.startswith("order_")]), 7)
        self.assertEqual(len([n for n in names if n.startswith("inventory_")]), 6)

    def test_skill_readers_are_three(self):
        catalog = SkillCatalog(Path(__file__).resolve().parents[1] / "skills")
        self.assertEqual(
            [tool.name for tool in catalog.tools()],
            ["list_skills", "read_skill", "read_skill_resource"],
        )

    def test_write_catalog_is_eight(self):
        self.assertEqual(len(WRITE_TOOLS), 8)

    def test_general_purpose_subagent_gets_same_write_interrupts(self):
        from src.agent.main_agent import _append_guarded_general_purpose

        subagents: list[dict] = []
        _append_guarded_general_purpose(subagents)
        self.assertEqual([spec["name"] for spec in subagents], ["general-purpose"])
        self.assertEqual(set(subagents[0]["interrupt_on"]), set(WRITE_TOOLS))
        self.assertTrue(subagents[0]["middleware"])


if __name__ == "__main__":
    unittest.main()

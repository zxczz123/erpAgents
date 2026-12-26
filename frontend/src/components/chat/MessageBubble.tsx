"use client";

import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { Bot, User } from "lucide-react";
import { ChatMessage } from "@/lib/types";
import ToolCallDisplay from "./ToolCallDisplay";
import StreamingText from "./StreamingText";

// Some model outputs omit the space after "#" headings or append a list/table
// directly to the heading line. Normalize those harmless formatting slips so
// the completed answer is rendered as Markdown instead of raw syntax.
function normalizeMarkdown(text: string): string {
  const lines = text.replace(/\r\n/g, "\n").split("\n");
  const output: string[] = [];
  for (let line of lines) {
    line = line.replace(/^(\s{0,3}#{1,6})(?=\S)/, "$1 ");
    const headingWithList = line.match(
      /^(\s{0,3}#{1,6}\s+.*?)(\d+\.\s+\*\*.*)$/
    );
    if (headingWithList) {
      output.push(headingWithList[1].trimEnd(), headingWithList[2]);
      continue;
    }
    const headingWithTable = line.match(
      /^(\s{0,3}#{1,6}\s+[^|]+?)(\|.*\|.*)$/
    );
    if (headingWithTable && (line.match(/\|/g)?.length || 0) >= 2) {
      output.push(headingWithTable[1].trimEnd(), "", headingWithTable[2]);
      continue;
    }
    output.push(line);
  }
  return output.join("\n");
}

interface Props {
  message: ChatMessage;
  isStreaming?: boolean;
  showToolCalls?: boolean;
}

export default function MessageBubble({
  message,
  isStreaming,
  showToolCalls = true,
}: Props) {
  const isUser = message.role === "user";

  return (
    <div
      className={`flex gap-3 animate-fade-in ${isUser ? "justify-end" : "justify-start"}`}
    >
      {!isUser && (
        <div className="w-8 h-8 rounded-full bg-blue-100 flex items-center justify-center shrink-0 mt-1">
          <Bot size={16} className="text-blue-600" />
        </div>
      )}

      <div
        className={`max-w-[75%] rounded-2xl px-4 py-3 ${
          isUser
            ? "bg-[#2563EB] text-white rounded-br-md"
            : "bg-white border border-gray-200 text-gray-800 rounded-bl-md shadow-sm"
        }`}
      >
        {/* 工具调用展示 */}
        {!isUser && showToolCalls && message.toolCalls && message.toolCalls.length > 0 && (
          <div className="mb-2">
            {message.toolCalls.map((tc) => (
              <ToolCallDisplay key={tc.id} toolCall={tc} />
            ))}
          </div>
        )}

        {/* 消息内容 */}
        {isUser ? (
          <p className="text-sm whitespace-pre-wrap">{message.content}</p>
        ) : message.content ? (
          <div className="text-sm markdown-body">
            <ReactMarkdown remarkPlugins={[remarkGfm]}>
              {normalizeMarkdown(message.content)}
            </ReactMarkdown>
            {isStreaming && (
              <span className="inline-block w-[2px] h-4 bg-blue-500 ml-0.5 align-middle animate-pulse" />
            )}
          </div>
        ) : isStreaming ? (
          <StreamingText text="" />
        ) : (
          <span className="text-sm text-gray-400">（无内容）</span>
        )}

        {/* 来源标识 */}
        {!isUser && message.source && message.source !== "main" && (
          <div className="mt-2 pt-1.5 border-t border-gray-100">
            <span className="text-[10px] text-gray-400">
              来自: {message.source === "analyst" ? "采购分析专家" : "采购订单专家"}
            </span>
          </div>
        )}
      </div>

      {isUser && (
        <div className="w-8 h-8 rounded-full bg-gray-200 flex items-center justify-center shrink-0 mt-1">
          <User size={16} className="text-gray-600" />
        </div>
      )}
    </div>
  );
}

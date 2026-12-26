"use client";

import { useCallback, useEffect, useRef } from "react";
import Sidebar from "@/components/sidebar/Sidebar";
import ChatArea from "@/components/chat/ChatArea";
import { useChat } from "@/hooks/useChat";
import { useHistory } from "@/hooks/useHistory";
import { getMessages } from "@/lib/api";
import { ChatMessage } from "@/lib/types";

function toChatMessages(data: unknown): ChatMessage[] {
  const root =
    data && typeof data === "object" ? (data as Record<string, unknown>) : {};
  const raw = Array.isArray(root.messages)
    ? root.messages
    : Array.isArray(data)
      ? data
      : [];
  return raw.map((item, idx) => {
    const m =
      item && typeof item === "object"
        ? (item as Record<string, unknown>)
        : {};
    return {
      id: (m.id as string) || `msg-${idx}`,
      role: (m.role as "user" | "assistant") || "assistant",
      content: (m.content as string) || "",
      source: m.source as string | undefined,
      toolCalls: m.toolCalls as ChatMessage["toolCalls"],
      timestamp: (m.timestamp as number) || Date.now(),
    };
  });
}

export default function Home() {
  const chat = useChat();
  const history = useHistory();
  const wasStreaming = useRef(false);
  const restoredRef = useRef(false);

  // 聊天结束后自动刷新历史列表
  useEffect(() => {
    if (wasStreaming.current && !chat.streaming) {
      // 延迟 500ms 等待后端保存完成
      const timer = setTimeout(() => history.refresh(), 500);
      return () => clearTimeout(timer);
    }
    wasStreaming.current = chat.streaming;
  }, [chat.streaming, history]);

  const handleSelectThread = useCallback(
    async (threadId: string) => {
      try {
        const data = await getMessages(threadId);
        chat.loadThread(threadId, toChatMessages(data));
      } catch {
        // 加载失败静默处理
      }
    },
    [chat]
  );

  // 刷新页面后恢复上次查看的会话；本地记录失效或没有消息时，
  // 依次向后查找最近一条真正有聊天记录的历史会话。
  useEffect(() => {
    if (restoredRef.current) return;
    if (chat.streaming || chat.messages.length > 0) return;
    const conversations = history.conversations;
    if (conversations.length === 0) return;
    restoredRef.current = true;
    let saved = "";
    try {
      saved = window.localStorage.getItem("erp_active_thread_id") || "";
    } catch {
      // ignore
    }
    const ordered = [...conversations];
    const savedIndex = ordered.findIndex((c) => c.thread_id === saved);
    if (savedIndex > 0) {
      const [savedConversation] = ordered.splice(savedIndex, 1);
      ordered.unshift(savedConversation);
    }
    void (async () => {
      for (const conversation of ordered) {
        try {
          const data = await getMessages(conversation.thread_id);
          const msgs = toChatMessages(data);
          if (msgs.length > 0) {
            chat.loadThread(conversation.thread_id, msgs);
            return;
          }
        } catch {
          // 跳过损坏/已删除的会话，继续找下一条有内容的历史。
        }
      }
    })();
  }, [chat, history.conversations]);

  const handleDeleteThread = useCallback(
    (threadId: string) => {
      history.remove(threadId);
      if (threadId === chat.threadId) {
        chat.newChat();
      }
    },
    [history, chat]
  );

  const handleSupplement = useCallback(
    (text: string) => {
      chat.resumeWith({ supplement: text });
    },
    [chat]
  );

  const handleResume = useCallback(
    (resume: Record<string, unknown>) => {
      chat.resumeWith(resume);
    },
    [chat]
  );

  return (
    <div className="flex h-screen overflow-hidden">
      <Sidebar
        conversations={history.conversations}
        activeThreadId={chat.threadId}
        searchQuery={history.searchQuery}
        onSearchChange={history.setSearchQuery}
        onNewChat={chat.newChat}
        onSelectThread={handleSelectThread}
        onDeleteThread={handleDeleteThread}
      />
      <ChatArea
        messages={chat.messages}
        streaming={chat.streaming}
        thinking={chat.thinking}
        interrupted={chat.interrupted}
        interruptData={chat.interruptData}
        todoItems={chat.todoItems}
        todoVisible={chat.todoVisible}
        pendingQueue={chat.pendingQueue}
        phase={chat.phase}
        phaseLabel={chat.phaseLabel}
        error={chat.error}
        onSend={chat.sendMessage}
        onSupplement={handleSupplement}
        onResume={handleResume}
      />
    </div>
  );
}

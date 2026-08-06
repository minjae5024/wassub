"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import {
  parseWorkspaceEvent,
  type WorkspaceEvent,
} from "@/features/workspace/model/workspace-event";
import {
  openAuthenticatedSse,
  type AuthenticatedSseStatus,
} from "@/lib/api/authenticated-sse-client";

export type WorkspaceSseStatus = "idle" | AuthenticatedSseStatus;
type WorkspaceEventHandler = (event: WorkspaceEvent) => void;

type WorkspaceSseContextValue = {
  status: WorkspaceSseStatus;
  subscribe(type: string, handler: WorkspaceEventHandler): () => void;
};

const WorkspaceSseContext = createContext<WorkspaceSseContextValue | null>(
  null,
);

export function WorkspaceSseProvider({ children }: { children: ReactNode }) {
  const activeWorkspace = useActiveWorkspace();
  const [status, setStatus] = useState<WorkspaceSseStatus>("idle");
  const subscribersRef = useRef(
    new Map<string, Set<WorkspaceEventHandler>>(),
  );

  const subscribe = useCallback(
    (type: string, handler: WorkspaceEventHandler) => {
      const subscribers = subscribersRef.current;
      const handlers = subscribers.get(type) ?? new Set<WorkspaceEventHandler>();
      handlers.add(handler);
      subscribers.set(type, handlers);

      return () => {
        handlers.delete(handler);
        if (handlers.size === 0) subscribers.delete(type);
      };
    },
    [],
  );

  useEffect(() => {
    if (activeWorkspace.status !== "ready") {
      return;
    }

    const workspaceId = activeWorkspace.workspace.workspaceId;
    const controller = new AbortController();
    let active = true;

    void openAuthenticatedSse({
      path: `/api/workspaces/${workspaceId}/sse/events`,
      signal: controller.signal,
      onStatusChange(nextStatus) {
        if (active) setStatus(nextStatus);
      },
      onMessage(message) {
        if (message.event === "connected") return;

        const event = parseWorkspaceEvent(message.data);
        if (!event || event.workspaceId !== workspaceId) return;

        for (const handler of subscribersRef.current.get(event.type) ?? []) {
          handler(event);
        }
      },
    });

    return () => {
      active = false;
      controller.abort();
    };
  }, [activeWorkspace]);

  const value = useMemo(() => ({ status, subscribe }), [status, subscribe]);
  return (
    <WorkspaceSseContext.Provider value={value}>
      {children}
    </WorkspaceSseContext.Provider>
  );
}

export function useWorkspaceEvent(
  type: string,
  handler: WorkspaceEventHandler,
) {
  const context = useContext(WorkspaceSseContext);
  if (!context) {
    throw new Error(
      "useWorkspaceEvent must be used within WorkspaceSseProvider",
    );
  }

  const handlerRef = useRef(handler);
  const subscribe = context.subscribe;

  useEffect(() => {
    handlerRef.current = handler;
  }, [handler]);

  useEffect(
    () => subscribe(type, (event) => handlerRef.current(event)),
    [subscribe, type],
  );
}

export function useWorkspaceSseStatus() {
  const context = useContext(WorkspaceSseContext);
  if (!context) {
    throw new Error(
      "useWorkspaceSseStatus must be used within WorkspaceSseProvider",
    );
  }
  return context.status;
}

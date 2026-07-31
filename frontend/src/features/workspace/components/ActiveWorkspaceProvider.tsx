"use client";

import {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import {
  getWorkspaceAccess,
  type WorkspaceSummary,
} from "@/features/workspace/api/workspace-api";

type ActiveWorkspaceState =
  | { status: "loading"; workspace: null; error: null }
  | { status: "ready"; workspace: WorkspaceSummary; error: null }
  | { status: "empty"; workspace: null; error: null }
  | { status: "error"; workspace: null; error: Error };

const ActiveWorkspaceContext = createContext<ActiveWorkspaceState | null>(null);

export function ActiveWorkspaceProvider({
  children,
}: {
  children: ReactNode;
}) {
  const [state, setState] = useState<ActiveWorkspaceState>({
    status: "loading",
    workspace: null,
    error: null,
  });

  useEffect(() => {
    let active = true;
    void getWorkspaceAccess()
      .then((access) => {
        if (!active) return;
        const workspace =
          access.workspaces.find((item) => !item.readonly) ??
          access.workspaces[0];
        setState(
          workspace
            ? { status: "ready", workspace, error: null }
            : { status: "empty", workspace: null, error: null },
        );
      })
      .catch((error: unknown) => {
        if (!active) return;
        setState({
          status: "error",
          workspace: null,
          error:
            error instanceof Error
              ? error
              : new Error("워크스페이스를 불러오지 못했습니다."),
        });
      });

    return () => {
      active = false;
    };
  }, []);

  const value = useMemo(() => state, [state]);
  return (
    <ActiveWorkspaceContext.Provider value={value}>
      {children}
    </ActiveWorkspaceContext.Provider>
  );
}

export function useActiveWorkspace() {
  const value = useContext(ActiveWorkspaceContext);
  if (!value) {
    throw new Error(
      "useActiveWorkspace must be used within ActiveWorkspaceProvider",
    );
  }
  return value;
}

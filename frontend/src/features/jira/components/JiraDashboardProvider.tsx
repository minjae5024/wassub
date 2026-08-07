"use client";

import { createContext, useContext, type ReactNode } from "react";
import {
  useJiraDashboard,
  type JiraDashboardController,
} from "@/features/jira/hooks/use-jira-dashboard";

const JiraDashboardContext = createContext<JiraDashboardController | null>(
  null,
);

export function JiraDashboardProvider({ children }: { children: ReactNode }) {
  const dashboard = useJiraDashboard();
  return (
    <JiraDashboardContext.Provider value={dashboard}>
      {children}
    </JiraDashboardContext.Provider>
  );
}

export function useJiraDashboardContext() {
  const context = useContext(JiraDashboardContext);
  if (!context) {
    throw new Error(
      "useJiraDashboardContext must be used within JiraDashboardProvider",
    );
  }
  return context;
}

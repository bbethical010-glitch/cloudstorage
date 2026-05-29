import { createContext } from "react";
import { AppState, GlobalContextType } from "./bridge";

export interface ActivityEvent {
  action: string;
  fileName: string;
  actor: string;
  timestamp: number;
  details: string;
}

export const AppStateContext = createContext<GlobalContextType | null>(null);
export const ActivityFeedContext = createContext<ActivityEvent[]>([]);

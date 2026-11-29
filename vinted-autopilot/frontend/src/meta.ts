import { createContext, useContext } from "react";

export type Meta = {
  auth_required: boolean;
  channels: Record<string, any>;
  categories: Record<string, string>;
  conditions: Record<string, string>;
  pipeline: { key: string; label: string; scope: string }[];
  notifications_enabled: boolean;
};
export const MetaCtx = createContext<Meta | null>(null);
export const useMeta = () => useContext(MetaCtx)!;

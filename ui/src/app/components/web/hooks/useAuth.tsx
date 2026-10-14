import React, { useState, useEffect, useContext } from "react";
import { consoleFetch } from "../../../lib/apiUtils";
import { AuthContext, AuthContextType } from "../../../contexts";

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [role, setRole] = useState<string | undefined>();
  const [displayName, setDisplayName] = useState<string | undefined>();
  const [profileId, setProfileId] = useState<string | undefined>();
  const [permissions, setPermissions] = useState<string[]>([]);
  const [isAuthenticated, setIsAuthenticated] = useState<boolean>(false);
  const [loading, setLoading] = useState<boolean>(true);

  useEffect(() => {
    const fetchUser = async () => {
      try {
        const token = sessionStorage.getItem("node_session_token") || sessionStorage.getItem("cloud_storage_android_token");
        if (!token) {
          setLoading(false);
          return;
        }

        const res = await consoleFetch("/api/auth/me", {
          headers: {
            "Authorization": `Bearer ${token}`
          }
        });
        
        if (res.ok) {
          const data = await res.json();
          setRole(data.role);
          setDisplayName(data.displayName);
          setProfileId(data.profileId);
          setPermissions(data.permissions || []);
          setIsAuthenticated(true);
        }
      } catch (error) {
        console.error("Auth fetch error:", error);
      } finally {
        setLoading(false);
      }
    };
    fetchUser();
  }, []);

  return (
    <AuthContext.Provider value={{ role, displayName, profileId, permissions, isAuthenticated, loading }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    // Provide a dummy fallback if used outside provider, or you can throw an error
    return {
      user: { role: undefined, username: undefined, permissions: [] },
      role: undefined,
      displayName: undefined,
      profileId: undefined,
      permissions: [],
      isAuthenticated: false,
      loading: false,
    };
  }
  
  // Return the new context data and a legacy `user` object to avoid breaking changes for existing code
  return {
    ...context,
    user: {
      role: context.role,
      displayName: context.displayName,
      permissions: context.permissions,
      profileId: context.profileId
    }
  };
};

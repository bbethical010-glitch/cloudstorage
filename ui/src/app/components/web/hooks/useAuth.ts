import { useState, useEffect } from "react";
import { useNavigate } from "react-router-dom";

interface UserInfo {
  role?: string;
  username?: string;
  permissions?: string[];
}

export const useAuth = () => {
  const [user, setUser] = useState<UserInfo | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const navigate = useNavigate();

  useEffect(() => {
    const checkAuth = async () => {
      try {
        // In a real app, this would check auth state with your backend
        // For now, we'll simulate checking localStorage or sessionStorage
        const token = sessionStorage.getItem("authToken") || sessionStorage.getItem("authToken");
        if (token) {
          // Decode JWT or call API to get user info
          // This is a simplified version - in reality you'd decode the JWT or call /api/auth/me
          const userInfo = {
            role: "owner",
            username: "admin",
            permissions: ["read", "write", "delete", "share"]
          };
          setUser(userInfo);
        } else {
          setUser(null);
        }
      } catch (error) {
        console.error("Error checking auth:", error);
        setUser(null);
      } finally {
        setLoading(false);
      }
    };

    checkAuth();
  }, []);

  const login = async (username: string, password: string) => {
    // In a real app, this would call your auth API
    // For demo purposes, we'll simulate a successful login
    return new Promise<void>((resolve) => {
      setTimeout(() => {
        // Mock successful login
        const userInfo = {
          role: "owner",
          username,
          permissions: ["read", "write", "delete", "share"]
        };
        sessionStorage.setItem("authToken", "mock-jwt-token");
        setUser(userInfo);
        resolve();
      }, 1000);
    });
  };

  const logout = () => {
    sessionStorage.removeItem("authToken");
    sessionStorage.removeItem("authToken");
    setUser(null);
    // Redirect to login page
    navigate("/login");
  };

  return {
    user,
    loading,
    login,
    logout,
    isAuthenticated: !!user
  };
};
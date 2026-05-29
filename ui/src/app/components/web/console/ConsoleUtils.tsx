import React from "react";

export const AnimatedFolder = ({ size = "small" }: { size?: "small" | "large" }) => (
  <div className={`folder-3d-wrapper folder-3d-${size}`}>
    <div className="file-v3">
      <div className="work-5"></div>
      <div className="work-4"></div>
      <div className="work-3"></div>
      <div className="work-2"></div>
      <div className="work-1"></div>
    </div>
  </div>
);

export const SquareLoader = ({ size = "md", color = "var(--accent)" }: { size?: "sm" | "md" | "lg", color?: string }) => {
  const scale = size === "sm" ? 0.3 : size === "lg" ? 1.2 : 0.8;
  return (
    <div className="premium-loader" style={{ transform: `rotate(45deg) scale(${scale})`, opacity: 0.8 }}>
      {[0, 1, 2, 3, 4, 5, 6, 7].map((i) => (
        <div key={i} className="loader-square" style={{ backgroundColor: color }} />
      ))}
    </div>
  );
};

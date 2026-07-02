import { motion } from "motion/react";
import { Server, Folder, Smartphone, Laptop } from "lucide-react";
import { useState, useEffect } from "react";

const messages = [
  "Your files remain within reach.",
  "Access them wherever you are."
];

export function LoadingScreen({ onComplete }: { onComplete: () => void }) {
  const [msgIndex, setMsgIndex] = useState(0);

  useEffect(() => {
    const timer = setInterval(() => {
      setMsgIndex((prev) => {
        if (prev < messages.length - 1) return prev + 1;
        clearInterval(timer);
        setTimeout(onComplete, 1000);
        return prev;
      });
    }, 2000);
    return () => clearInterval(timer);
  }, [onComplete]);

  return (
    <div className="fixed inset-0 bg-[var(--surface-frost-white)] flex flex-col items-center justify-center z-[100]">
      {/* Folder Animation */}
      <div className="relative w-80 h-32 mb-16 flex items-center justify-between px-8">
        {/* Device 1 (Smartphone) */}
        <div className="p-4 bg-[#1F2937] border border-[#374151] rounded-2xl shadow-lg z-10">
          <Smartphone className="w-10 h-10 text-[#E5E7EB]" />
        </div>

        {/* Connection Line */}
        <div className="absolute left-24 right-24 h-0.5 bg-[#1F2937] top-1/2 -translate-y-1/2 border-dashed border-t-2 border-[#374151]" />

        {/* Moving Folder */}
        <motion.div 
          className="absolute top-1/2 -translate-y-1/2 p-2 bg-[#6fc2ff]/20 border border-[#6fc2ff]/40 rounded-xl shadow-2xl z-20"
          initial={{ left: "25%", opacity: 0 }}
          animate={{ left: "65%", opacity: [0, 1, 1, 0] }}
          transition={{ duration: 2, repeat: Infinity, ease: "easeInOut" }}
        >
          <Folder className="w-8 h-8 text-[#6fc2ff] fill-[#6fc2ff]/20" />
        </motion.div>

        {/* Device 2 (Laptop) */}
        <div className="p-4 bg-[#1F2937] border border-[#374151] rounded-2xl shadow-lg z-10">
          <Laptop className="w-10 h-10 text-[#38c1b0]" />
        </div>
      </div>

      {/* Logo & Status */}
      <div className="text-center mt-4">
        <h1 className="text-2xl font-bold text-[#E5E7EB] tracking-tight mb-4 flex items-center justify-center gap-3">
          <div className="w-8 h-8 bg-[#6fc2ff] rounded-lg flex items-center justify-center">
            <Server className="w-5 h-5 text-white" />
          </div>
          Easy Storage Cloud
        </h1>
        
        <div className="h-6 overflow-hidden">
          <motion.p
            key={msgIndex}
            initial={{ y: 20, opacity: 0 }}
            animate={{ y: 0, opacity: 1 }}
            exit={{ y: -20, opacity: 0 }}
            className="text-sm font-medium text-[#9CA3AF]"
          >
            {messages[msgIndex]}
          </motion.p>
        </div>

        {/* Progress Bar */}
        <div className="w-48 h-1 bg-[#1F2937] rounded-full mt-6 mx-auto overflow-hidden">
          <motion.div 
            className="h-full bg-[#6fc2ff]"
            initial={{ width: "0%" }}
            animate={{ width: `${((msgIndex + 1) / messages.length) * 100}%` }}
            transition={{ duration: 0.5 }}
          />
        </div>
      </div>
    </div>
  );
}

import { motion } from "motion/react";
import { Cloud, ArrowRight } from "lucide-react";
import { Button } from "../ui/button";

interface WelcomeScreenProps {
  onStart: () => void;
  onSkip: () => void;
}

export function WelcomeScreen({ onStart, onSkip }: WelcomeScreenProps) {
  return (
    <div className="min-h-screen bg-background flex flex-col items-center justify-center p-6 text-center overflow-hidden relative">
      <div className="absolute top-6 right-6 z-50">
        <Button 
          variant="ghost" 
          onClick={onSkip}
          className="text-muted-foreground hover:text-foreground hover:bg-muted/50"
        >
          Skip Tutorial
        </Button>
      </div>

      <motion.div
        initial={{ opacity: 0, scale: 0.9, y: 20 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        transition={{ duration: 0.35, ease: "easeOut" }}
        className="mb-12 z-10"
      >
        <div className="w-24 h-24 bg-gradient-to-br from-primary to-highlight rounded-[2rem] flex items-center justify-center shadow-2xl shadow-primary/20 mb-8 mx-auto relative group">
          <Cloud className="w-12 h-12 text-primary-foreground group-hover:scale-110 transition-transform duration-250" />
        </div>
        
        <h1 className="text-4xl md:text-5xl font-extrabold text-foreground mb-4 tracking-tight">
          Welcome to <br />
          <span className="text-transparent bg-clip-text bg-gradient-to-r from-primary to-highlight">
            Easy Storage Cloud
          </span>
        </h1>
        
        <p className="text-lg text-muted-foreground max-w-sm mx-auto leading-relaxed">
          Turn your external storage into a personal cloud platform. Access securely from anywhere.
        </p>
      </motion.div>

      <motion.div
        initial={{ opacity: 0, y: 20 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ delay: 0.2, duration: 0.35, ease: "easeOut" }}
        className="w-full max-w-xs space-y-4 z-10"
      >
        <Button 
          onClick={onStart}
          className="w-full h-14 bg-primary hover:bg-primary/90 text-primary-foreground rounded-2xl text-lg font-bold group shadow-xl shadow-primary/20"
        >
          Get Started
          <ArrowRight className="ml-2 w-5 h-5 group-hover:translate-x-1 transition-transform duration-150" />
        </Button>
      </motion.div>

      {/* Decorative background elements */}
      <div className="absolute top-1/4 -left-20 w-64 h-64 bg-primary/10 blur-[100px] rounded-full pointer-events-none" />
      <div className="absolute bottom-1/4 -right-20 w-64 h-64 bg-highlight/10 blur-[100px] rounded-full pointer-events-none" />
    </div>
  );
}

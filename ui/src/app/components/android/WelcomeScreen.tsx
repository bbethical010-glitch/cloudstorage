import { motion } from "motion/react";
import { Cloud, ArrowRight } from "lucide-react";
import { Button } from "../ui/button";
import { useNavigate } from "react-router";

interface WelcomeScreenProps {
  onStart?: () => void;
  onSkip?: () => void;
}

export function WelcomeScreen({ onStart, onSkip }: WelcomeScreenProps) {
  const navigate = useNavigate();

  const handleStart = () => {
    if (onStart) onStart();
    else navigate("/onboarding");
  };

  const handleSkip = () => {
    if (onSkip) onSkip();
    else {
      localStorage.setItem("hasSeenTutorial", "true");
      navigate("/");
    }
  };

  return (
    <div className="min-h-screen bg-background flex flex-col items-center justify-center p-6 text-center overflow-hidden relative">
      <div className="absolute inset-0 bg-gradient-to-br from-background via-background to-muted/20 pointer-events-none" />
      <div className="absolute top-1/4 -left-32 w-96 h-96 bg-primary/20 blur-[120px] rounded-full pointer-events-none" />
      <div className="absolute bottom-1/4 -right-32 w-96 h-96 bg-accent/20 blur-[120px] rounded-full pointer-events-none" />

      <div className="absolute top-6 right-6 z-50">
        <Button 
          variant="ghost" 
          onClick={handleSkip}
          className="text-muted-foreground hover:text-foreground glass-panel backdrop-blur-md rounded-full px-6 py-2 border border-white/10 dark:border-white/5"
        >
          Skip
        </Button>
      </div>

      <motion.div
        initial={{ opacity: 0, scale: 0.95, y: 20 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        transition={{ duration: 0.5, ease: [0.16, 1, 0.3, 1] }}
        className="mb-12 z-10 w-full max-w-md"
      >
        <div className="w-32 h-32 glass-panel backdrop-blur-xl border border-white/20 dark:border-white/10 rounded-[2.5rem] flex items-center justify-center shadow-2xl shadow-primary/20 mb-10 mx-auto relative group overflow-hidden">
          <div className="absolute inset-0 bg-gradient-to-br from-primary/20 to-accent/20 group-hover:scale-110 transition-transform duration-500" />
          <Cloud className="w-14 h-14 text-primary relative z-10 drop-shadow-md group-hover:scale-110 transition-transform duration-500" />
        </div>
        
        <h1 className="text-4xl md:text-5xl font-extrabold text-foreground mb-6 tracking-tight">
          Your Cloud.<br />
          <span className="text-transparent bg-clip-text bg-gradient-to-r from-primary via-accent to-primary animate-gradient-x">
            Your Terms.
          </span>
        </h1>
        
        <p className="text-lg text-muted-foreground px-4 leading-relaxed font-medium">
          Transform any local storage into a secure, globally accessible personal cloud.
        </p>
      </motion.div>

      <motion.div
        initial={{ opacity: 0, y: 20 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ delay: 0.2, duration: 0.5, ease: [0.16, 1, 0.3, 1] }}
        className="w-full max-w-sm space-y-4 z-10 mt-8"
      >
        <Button 
          onClick={handleStart}
          className="w-full h-16 bg-primary hover:bg-primary/90 text-primary-foreground rounded-full text-lg font-bold group shadow-[0_0_40px_rgba(var(--primary),0.3)] hover:shadow-[0_0_60px_rgba(var(--primary),0.4)] transition-all duration-300"
        >
          Begin Journey
          <ArrowRight className="ml-2 w-5 h-5 group-hover:translate-x-1 transition-transform duration-300" />
        </Button>
      </motion.div>
    </div>
  );
}

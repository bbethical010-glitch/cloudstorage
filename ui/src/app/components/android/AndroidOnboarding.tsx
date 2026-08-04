import { useState } from "react";
import { motion, AnimatePresence } from "motion/react";
import { Folder, Globe, QrCode, Shield, ShieldAlert, ChevronRight, Check } from "lucide-react";
import { Button } from "../ui/button";

const onboardingSteps = [
  {
    title: "Your files stay on your device",
    description: "Choose any folder, SD card, or drive you want to access.",
    icon: Folder,
    color: "text-primary",
    bgColor: "bg-primary/10",
  },
  {
    title: "Access from anywhere",
    description: "Open your files from any browser while your device is online.",
    icon: Globe,
    color: "text-success",
    bgColor: "bg-success/10",
  },
  {
    title: "Share securely",
    description: "Generate secure links and QR codes to share files with others.",
    icon: QrCode,
    color: "text-accent",
    bgColor: "bg-accent/10",
  },
  {
    title: "No cloud copy required",
    description: "Your files remain on your device. We don't store them for you.",
    icon: Shield,
    color: "text-warning",
    bgColor: "bg-warning/10",
  },
  {
    title: "Important to know",
    description: "Files remain available while this device is online. Keep a separate backup of important files.",
    icon: ShieldAlert,
    color: "text-destructive",
    bgColor: "bg-destructive/10",
    isDisclosure: true
  }
];

interface AndroidOnboardingProps {
  onComplete?: () => void;
}

export function AndroidOnboarding({ onComplete }: AndroidOnboardingProps) {
  const [currentStep, setCurrentStep] = useState(0);
  const [hasAcceptedBackup, setHasAcceptedBackup] = useState(false);

  const handleComplete = () => {
    localStorage.setItem("hasSeenTutorial", "true");
    if (onComplete) {
      onComplete();
    } else {
      window.location.hash = window.Android ? "#/" : "#/console";
    }
  };

  const handleNext = () => {
    if (currentStep < onboardingSteps.length - 1) {
      setCurrentStep(currentStep + 1);
    } else {
      if (!hasAcceptedBackup) return; 
      localStorage.setItem("hasAcceptedBackup", "true");
      handleComplete();
    }
  };

  const handleSkip = () => {
    handleComplete();
  };

  const step = onboardingSteps[currentStep];
  const Icon = step.icon;
  const isLast = currentStep === onboardingSteps.length - 1;

  return (
    <div className="min-h-screen bg-background flex flex-col items-center justify-between p-6 overflow-hidden relative">
      <div className="absolute inset-0 bg-gradient-to-br from-background via-background to-muted/20 pointer-events-none" />
      <div className={`absolute top-1/4 -left-32 w-96 h-96 blur-[120px] rounded-full pointer-events-none transition-colors duration-700 ${step.bgColor.replace('/10', '/20')}`} />

      <div className="w-full flex justify-end z-50 pt-4">
        <Button 
          variant="ghost" 
          onClick={handleSkip}
          className="text-muted-foreground font-medium hover:text-foreground glass-panel backdrop-blur-md rounded-full px-5 py-2 border border-white/10 dark:border-white/5"
        >
          Skip
        </Button>
      </div>

      <div className="flex-1 flex flex-col items-center justify-center w-full max-w-sm relative z-10 -mt-10">
        <AnimatePresence mode="wait">
          <motion.div
            key={currentStep}
            initial={{ opacity: 0, scale: 0.95, x: 20 }}
            animate={{ opacity: 1, scale: 1, x: 0 }}
            exit={{ opacity: 0, scale: 0.95, x: -20 }}
            transition={{ duration: 0.4, ease: [0.16, 1, 0.3, 1] }}
            className="w-full text-center"
          >
            <div className={`w-32 h-32 mx-auto glass-panel backdrop-blur-xl border border-white/20 dark:border-white/10 rounded-[2.5rem] flex items-center justify-center shadow-2xl mb-10 relative overflow-hidden group`}>
              <div className={`absolute inset-0 ${step.bgColor} group-hover:scale-110 transition-transform duration-500`} />
              <Icon className={`w-14 h-14 ${step.color} relative z-10 drop-shadow-md`} />
            </div>

            <h2 className="text-3xl font-extrabold text-foreground mb-4 tracking-tight">
              {step.title}
            </h2>
            <p className="text-muted-foreground text-lg leading-relaxed px-4 font-medium">
              {step.description}
            </p>

            {step.isDisclosure && (
              <motion.div 
                initial={{ opacity: 0, y: 10 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ delay: 0.2 }}
                className="mt-10 mx-2 p-5 glass-panel backdrop-blur-lg border border-destructive/20 rounded-3xl text-left shadow-lg shadow-destructive/5"
              >
                <label className="flex items-start gap-4 cursor-pointer group">
                  <div className="relative flex items-center justify-center mt-1">
                    <input 
                      type="checkbox" 
                      className="peer sr-only"
                      checked={hasAcceptedBackup}
                      onChange={(e) => setHasAcceptedBackup(e.target.checked)}
                    />
                    <div className="w-6 h-6 rounded-md border-2 border-destructive/50 peer-checked:bg-destructive peer-checked:border-destructive transition-all duration-200 flex items-center justify-center group-hover:border-destructive">
                      <Check className="w-4 h-4 text-destructive-foreground opacity-0 peer-checked:opacity-100 transition-opacity duration-200" strokeWidth={3} />
                    </div>
                  </div>
                  <span className="text-base font-medium text-foreground leading-snug">
                    I understand that Easy Storage Cloud does not back up my files automatically.
                  </span>
                </label>
              </motion.div>
            )}
          </motion.div>
        </AnimatePresence>
      </div>

      <div className="w-full max-w-sm flex flex-col items-center gap-8 pb-10 z-10">
        <div className="flex gap-2.5">
          {onboardingSteps.map((_, i) => (
            <div 
              key={i}
              className={`h-2 rounded-full transition-all duration-500 ease-[0.16,1,0.3,1] ${
                i === currentStep 
                  ? "w-10 bg-foreground shadow-[0_0_10px_rgba(var(--foreground),0.3)]" 
                  : "w-2 bg-muted-foreground/30 hover:bg-muted-foreground/50"
              }`}
            />
          ))}
        </div>

        <Button 
          onClick={handleNext}
          disabled={isLast && !hasAcceptedBackup}
          className={`w-full h-16 rounded-full text-lg font-bold group shadow-xl transition-all duration-300 ${
            isLast
              ? "bg-foreground hover:bg-foreground/90 text-background shadow-foreground/20 hover:shadow-foreground/30"
              : "bg-primary hover:bg-primary/90 text-primary-foreground shadow-primary/20 hover:shadow-[0_0_40px_rgba(var(--primary),0.4)]"
          }`}
        >
          {isLast ? "Enter Cloud" : "Continue"}
          {!isLast && <ChevronRight className="ml-2 w-5 h-5 group-hover:translate-x-1 transition-transform duration-300" />}
        </Button>
      </div>
    </div>
  );
}

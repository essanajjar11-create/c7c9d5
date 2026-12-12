import React from 'react';
import { AlertTriangle, CheckCircle2, Info, X, XCircle } from 'lucide-react';
import type { ToastMessage } from '../types/hub';

interface ToastContainerProps {
  toasts: ToastMessage[];
  onDismiss: (id: string) => void;
}

export const ToastContainer: React.FC<ToastContainerProps> = ({ toasts, onDismiss }) => {
  if (toasts.length === 0) return null;

  return (
    <div className="fixed bottom-5 right-5 z-50 flex flex-col gap-2 max-w-sm w-full pointer-events-none">
      {toasts.map((toast) => {
        const Icon =
          toast.variant === 'success'
            ? CheckCircle2
            : toast.variant === 'warning'
            ? AlertTriangle
            : toast.variant === 'error'
            ? XCircle
            : Info;

        const accentClass =
          toast.variant === 'success'
            ? 'text-accent border-accent/30'
            : toast.variant === 'warning'
            ? 'text-amber-600 dark:text-amber-300 border-amber-500/35'
            : toast.variant === 'error'
            ? 'text-rose-600 dark:text-rose-400 border-rose-500/35'
            : 'text-primary border-primary/30';

        return (
          <div
            key={toast.id}
            className={`pointer-events-auto bg-surface border rounded-2xl p-3.5 shadow-lg flex items-start gap-3 ${accentClass}`}
          >
            <Icon className="w-4 h-4 mt-0.5 shrink-0" />
            <div className="min-w-0 flex-1">
              <p className="text-xs font-semibold text-text-main">{toast.title}</p>
              {toast.description && (
                <p className="text-[11px] text-text-muted mt-0.5 leading-snug">
                  {toast.description}
                </p>
              )}
            </div>
            <button
              type="button"
              onClick={() => onDismiss(toast.id)}
              className="text-text-subtle hover:text-text-main p-0.5 rounded-lg"
              aria-label="Dismiss notification"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        );
      })}
    </div>
  );
};

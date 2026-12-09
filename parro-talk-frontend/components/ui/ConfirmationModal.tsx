"use client";

import { Button, type ButtonVariant } from "./Button";
import { X } from "lucide-react";
import { useEffect, useMemo } from "react";

interface ConfirmationModalProps {
  isOpen: boolean;
  onClose?: () => void;
  onCancel?: () => void;
  onConfirm: () => void;
  title: string;
  message: string;
  confirmText?: string;
  cancelText?: string;
  confirmVariant?: ButtonVariant;
  secondaryActionText?: string;
  onSecondaryAction?: () => void;
  isLoading?: boolean;
}

export default function ConfirmationModal({
  isOpen,
  onClose,
  onCancel,
  onConfirm,
  title,
  message,
  confirmText = "Confirm",
  cancelText = "Cancel",
  confirmVariant = "dark",
  secondaryActionText,
  onSecondaryAction,
  isLoading = false,
}: ConfirmationModalProps) {
  const handleClose = useMemo(
    () => onClose ?? onCancel ?? (() => {}),
    [onClose, onCancel],
  );

  // Close on Escape key
  useEffect(() => {
    const handleEsc = (e: KeyboardEvent) => {
      if (e.key === "Escape") handleClose();
    };
    window.addEventListener("keydown", handleEsc);
    return () => window.removeEventListener("keydown", handleEsc);
  }, [handleClose]);

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-[100] flex items-center justify-center p-4 sm:p-6">
      {/* Backdrop */}
      <div 
        className="absolute inset-0 bg-gray-900/60 backdrop-blur-sm transition-opacity"
        onClick={handleClose}
      />
      
      {/* Modal Card */}
      <div className="relative bg-white w-full max-w-sm rounded-[2rem] shadow-2xl border border-gray-100 p-8 flex flex-col items-center text-center animate-in fade-in zoom-in duration-300">
        <Button 
          variant="ghost"
          size="icon"
          onClick={handleClose}
          className="absolute top-6 right-6 text-gray-400 hover:text-gray-600 hover:bg-gray-50 !rounded-full"
          aria-label="Close"
        >
          <X className="w-5 h-5" />
        </Button>

        <div className="w-16 h-16 bg-orange-50 text-orange-500 rounded-full flex items-center justify-center mb-6">
          <svg className="w-8 h-8" fill="none" viewBox="0 0 24 24" stroke="currentColor">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z" />
          </svg>
        </div>

        <h3 className="text-2xl font-black text-gray-900 mb-2">{title}</h3>
        <p className="text-gray-500 font-medium mb-8 leading-relaxed">
          {message}
        </p>

        <div className="flex flex-col gap-3 w-full">
          {secondaryActionText && onSecondaryAction && (
            <Button
              variant="primary"
              size="lg"
              onClick={onSecondaryAction}
              disabled={isLoading}
              className="w-full font-black"
            >
              {secondaryActionText}
            </Button>
          )}
          <div className="flex flex-col sm:flex-row gap-3 w-full">
            <Button
              variant="secondary"
              size="lg"
              onClick={handleClose}
              disabled={isLoading}
              className="flex-1 font-bold bg-gray-50 text-gray-500 hover:bg-gray-100 border-none shadow-none"
            >
              {cancelText}
            </Button>
            <Button
              variant={confirmVariant}
              size="lg"
              onClick={onConfirm}
              isLoading={isLoading}
              className="flex-1 font-black"
            >
              {confirmText}
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}


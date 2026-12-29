import { useState } from "react";
import { toast } from "sonner";
import { getApiErrorMessage } from "@/shared/api/error-message";
import { sendVerificationCode, verifyEmail } from "../api/user.api";

export function useEmailVerification() {
  const [pendingVerificationEmail, setPendingVerificationEmail] = useState("");
  const [verifiedEmail, setVerifiedEmail] = useState("");
  const [authCode, setAuthCode] = useState("");
  const [verifying, setVerifying] = useState(false);
  const [sending, setSending] = useState(false);

  const sendCode = async (email: string, onSent?: () => void) => {
    setSending(true);
    try {
      await sendVerificationCode({ email });
      setPendingVerificationEmail(email);
      setAuthCode("");
      onSent?.();
      toast.success("인증 코드가 전송되었습니다.");
    } catch (error: unknown) {
      toast.error(getApiErrorMessage(error, "인증 코드 전송 실패"));
    } finally {
      setSending(false);
    }
  };

  const verifyCode = async (email: string, onVerified?: () => void) => {
    if (verifying || authCode.length !== 6 || pendingVerificationEmail !== email) return;
    setVerifying(true);
    try {
      await verifyEmail({ email, code: authCode });
      setVerifiedEmail(email);
      setPendingVerificationEmail("");
      onVerified?.();
      toast.success("이메일이 인증되었습니다.");
    } catch (error: unknown) {
      toast.error(getApiErrorMessage(error, "인증 실패"));
    } finally {
      setVerifying(false);
    }
  };

  return {
    pendingVerificationEmail,
    setPendingVerificationEmail,
    verifiedEmail,
    authCode,
    setAuthCode,
    verifying,
    sending,
    sendCode,
    verifyCode,
  };
}

export interface Subscription {
  id: number;
  courseKey: string;
  courseName: string;
  professorName: string;
  isActive: boolean;
  createdAt: string;
}

export interface SubscriptionRequest {
  courseKey: string;
}

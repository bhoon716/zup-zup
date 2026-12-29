export interface WishlistResponse {
  id: number;
  userId?: number;
  courseKey: string;
  courseName: string;
  professor: string;
  classification: string;
  credits: string;
  classTime: string;
  capacity: number;
  current: number;
  available: number;
  subjectCode: string;
  classNumber: string;
  createdAt: string;
}

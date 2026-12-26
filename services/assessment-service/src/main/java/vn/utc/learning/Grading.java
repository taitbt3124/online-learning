package vn.utc.learning;

/** Pure scoring rule for one multiple-choice question: 100 when correct, 0 otherwise. */
class Grading {
    static int score(int correct,int answer,int size) {
        ApiSupport.require(answer>=0 && answer<size && correct>=0 && correct<size,"Đáp án không hợp lệ");
        return answer==correct ? 100 : 0;
    }
}

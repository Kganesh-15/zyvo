const courses = [
  {
    title: "Data Structures & Algorithms: Interview Mastery",
    description: "Advanced DSA for software engineering interviews and competitive programming: complexity analysis, hashing, sliding windows and tree traversals, with worked examples and quizzes.",
    priceMinor: 49900,
    lessons: [
      {
        title: "Time and Space Complexity",
        content: "Big-O notation describes how running time or memory grows as input size n grows. Constants and lower-order terms are dropped, so 3n^2 + 5n is O(n^2). Common classes, from fastest to slowest: O(1), O(log n), O(n), O(n log n), O(n^2). Binary search halves the search range on every step, which is why it runs in O(log n). Amortized analysis averages the cost of operations over a sequence: a dynamic array occasionally copies all its elements when it grows, but because the capacity doubles, the average cost per append is O(1).",
        example: "for i in range(n):\n    for j in range(n):\n        total += 1\nThe inner body runs n * n times, so the time is O(n^2). Memory is O(1) because only one counter is used.",
        exercise: "Write down the Big-O time complexity of: (a) reading the first element of a list, (b) a single loop over n items that does constant work, (c) a loop that halves n each step. Then check your answers with the quiz.",
        quiz: [
          {
            question: "What is the time complexity of binary search on a sorted array of n items?",
            options: ["O(n)", "O(log n)", "O(1)", "O(n log n)"],
            correctOption: 1,
            explanation: "Each comparison halves the remaining range, so about log2(n) steps are needed."
          },
          {
            question: "Why is appending to a dynamic array O(1) amortized, even though some appends copy the whole array?",
            options: ["It never needs to resize", "The copying cost is spread over many cheap appends", "It stores items in a linked list", "It sorts the items on each append"],
            correctOption: 1,
            explanation: "Capacity doubles, so the expensive copies happen rarely and their cost is shared across all earlier appends."
          }
        ]
      },
      {
        title: "Hash Maps and the Sliding Window Technique",
        content: "A hash map stores key-value pairs and finds a key in O(1) average time when the hash function spreads keys evenly. Collisions can push a lookup toward O(n) in the worst case. The sliding window technique solves many substring and subarray problems in O(n) by moving two pointers forward and never re-scanning elements. For example, to find the longest substring without repeating characters, keep a map from each character to its last index. When a repeat appears inside the current window, move the left edge just past the previous occurrence.",
        example: "s = \"abcabcbb\"\nThe longest window without repeats is \"abc\" with length 3. The window moves forward once per character, so the total work is O(n).",
        exercise: "Using the sliding window idea, find the longest run of consecutive 1s after flipping at most one 0 in a binary array. Explain in one sentence why the left pointer never moves backward.",
        quiz: [
          {
            question: "What is the average lookup time in a well-distributed hash map?",
            options: ["O(n)", "O(log n)", "O(1)", "O(n^2)"],
            correctOption: 2,
            explanation: "With a good hash function and few collisions, a lookup takes constant time on average."
          },
          {
            question: "The main benefit of the sliding window technique is that it avoids:",
            options: ["Recomputing every subarray from scratch", "Using recursion", "Sorting the input", "Using any extra memory"],
            correctOption: 0,
            explanation: "The window reuses the work from the previous position instead of checking each subarray separately."
          }
        ]
      },
      {
        title: "Trees, BFS and DFS",
        content: "A binary tree node has at most two children. Depth-first search (DFS) goes as deep as possible before backtracking; it is usually written recursively or with an explicit stack. Breadth-first search (BFS) visits nodes level by level and uses a queue. In a binary search tree, an inorder traversal (left, node, right) visits values in sorted ascending order. Searching a BST takes O(h) time, where h is the height, which is O(log n) for a balanced tree but O(n) for a skewed one.",
        example: "Level-order traversal of a tree with root 1, children 2 and 3, and 2's child 4: the queue order is 1, 2, 3, 4. A DFS preorder of the same tree is 1, 2, 4, 3.",
        exercise: "For a BST built by inserting 5, 3, 8, 1, 4, write the inorder traversal and state its height.",
        quiz: [
          {
            question: "An inorder traversal of a binary search tree produces values in which order?",
            options: ["Random order", "Level order", "Sorted ascending order", "Only descending order"],
            correctOption: 2,
            explanation: "Visiting left, node, right in a BST gives the keys in increasing order."
          },
          {
            question: "Which data structure does BFS use to keep track of nodes to visit?",
            options: ["Stack", "Queue", "Heap", "Hash table"],
            correctOption: 1,
            explanation: "BFS processes nodes in first-in, first-out order, so it uses a queue."
          }
        ]
      }
    ]
  },
  {
    title: "Database Management Systems: Normalization, Indexing and Transactions",
    description: "Core DBMS concepts used in placements and system design: normal forms, B+ tree indexes and ACID transactions with isolation levels.",
    priceMinor: 59900,
    lessons: [
      {
        title: "Normalization: 1NF, 2NF and 3NF",
        content: "Normalization reduces redundancy and update anomalies. First normal form (1NF) requires atomic column values and no repeating groups. Second normal form (2NF) requires that no non-key attribute depends on only part of a composite key. Third normal form (3NF) requires that no non-key attribute depends on another non-key attribute, which is a transitive dependency. BCNF is a stricter form in which every determinant is a candidate key.",
        example: "A table (StudentID, CourseID, CourseName, Grade) with composite key (StudentID, CourseID) has CourseName depending only on CourseID. That partial dependency violates 2NF, so CourseName moves to a separate Courses table.",
        exercise: "Given R(EmpID, DeptID, DeptName), where EmpID is the key, identify the transitive dependency and split the table into 3NF.",
        quiz: [
          {
            question: "Which normal form requires every column value to be atomic?",
            options: ["1NF", "2NF", "3NF", "BCNF"],
            correctOption: 0,
            explanation: "First normal form forbids multi-valued and composite values inside a single column."
          },
          {
            question: "In a table with composite key (StudentID, CourseID), CourseName depends only on CourseID. Which rule is violated?",
            options: ["1NF", "2NF", "3NF", "No rule is violated"],
            correctOption: 1,
            explanation: "A non-key attribute depending on part of a composite key is a partial dependency, which 2NF forbids."
          }
        ]
      },
      {
        title: "Indexing with B+ Trees",
        content: "An index is a separate structure that lets the database find rows without scanning the whole table. Most relational databases use B+ trees. Every node holds many keys, so the tree has high fan-out and stays shallow, which means few disk reads per lookup. All data pointers sit in the leaf nodes, and the leaves are linked, so range queries can read neighbouring leaves in order. The trade-off is that every insert, update or delete must also update the index, and the index consumes extra storage.",
        example: "CREATE INDEX idx_emp_dept ON employees(dept_id);\nA query such as WHERE dept_id = 7 can use this index instead of reading every row.",
        exercise: "Explain why a B+ tree with a fan-out of 200 and 1 million rows usually needs only about three levels.",
        quiz: [
          {
            question: "Why are B+ trees well suited to disk-based databases?",
            options: ["They keep all data in RAM", "High fan-out keeps the height low, so fewer disk reads are needed", "They do not need balancing", "They sort data only at insert time"],
            correctOption: 1,
            explanation: "Each node holds many keys, so a lookup touches only a few disk pages."
          },
          {
            question: "What is the main trade-off of adding an index to a column?",
            options: ["It makes all writes faster", "It speeds up reads on that column but adds write overhead and storage", "It removes the need for a primary key", "It uses no storage"],
            correctOption: 1,
            explanation: "Reads on the indexed column get faster, but every write must also maintain the index."
          }
        ]
      },
      {
        title: "ACID Transactions and Isolation Levels",
        content: "A transaction is a group of operations that succeeds or fails as one unit. ACID describes its guarantees: Atomicity (all or nothing), Consistency (constraints remain valid), Isolation (concurrent transactions do not see each other's partial work) and Durability (committed data survives crashes). Isolation levels trade correctness for concurrency. Read uncommitted allows dirty reads. Read committed prevents dirty reads. Repeatable read prevents non-repeatable reads. Serializable behaves as if transactions ran one after another.",
        example: "Transfer 500 from account A to B inside one transaction: debit A and credit B both commit, or neither does. A crash between the two statements leaves no money lost.",
        exercise: "For each anomaly (dirty read, non-repeatable read, phantom read), name the lowest isolation level that prevents it.",
        quiz: [
          {
            question: "Which ACID property guarantees that a transaction is all-or-nothing?",
            options: ["Atomicity", "Consistency", "Isolation", "Durability"],
            correctOption: 0,
            explanation: "Atomicity means either every operation in the transaction is applied or none is."
          },
          {
            question: "Which isolation level prevents dirty reads?",
            options: ["Read uncommitted", "Read committed", "None of them", "Only durability prevents them"],
            correctOption: 1,
            explanation: "Read committed only lets a transaction see data that other transactions have committed."
          }
        ]
      }
    ]
  },
  {
    title: "Quantitative Aptitude for Competitive Exams",
    description: "Advanced quant for SSC, banking and state recruitment exams: percentages, time-speed-distance, ratio and averages, with shortcut methods and timed practice questions.",
    priceMinor: 29900,
    lessons: [
      {
        title: "Percentages and Profit & Loss",
        content: "Percentage change is (new - old) / old x 100. Successive changes do not simply add: a 20% increase followed by a 20% decrease gives a net change of 1.2 x 0.8 = 0.96, which is a 4% decrease. Profit percent is calculated on cost price (CP): Profit% = (SP - CP) / CP x 100. Discount is calculated on the marked price, and a shopkeeper who gives a 10% discount on a 20% markup still earns a profit.",
        example: "CP = 400, SP = 500. Profit = 100, Profit% = 100/400 x 100 = 25%.",
        exercise: "A shopkeeper marks an item 40% above CP and gives a 25% discount. Find the profit percent.",
        quiz: [
          {
            question: "A price rises by 20% and then falls by 20%. What is the net change?",
            options: ["0%", "4% decrease", "4% increase", "2% decrease"],
            correctOption: 1,
            explanation: "1.2 x 0.8 = 0.96, so the final price is 4% lower than the original."
          },
          {
            question: "An item costs 400 and sells for 500. What is the profit percent?",
            options: ["20%", "25%", "30%", "100%"],
            correctOption: 1,
            explanation: "Profit is 100 on a cost of 400, which is 25%."
          }
        ]
      },
      {
        title: "Time, Speed and Distance",
        content: "Speed = Distance / Time. Convert units carefully: 1 m/s = 3.6 km/h. When the same distance is covered at two different speeds a and b, the average speed is the harmonic mean 2ab / (a + b), not the simple average. For a train crossing a pole, the distance is the train's own length. For a train crossing a platform, the distance is train length plus platform length.",
        example: "Equal distances at 60 km/h and 40 km/h: average speed = 2 x 60 x 40 / (60 + 40) = 48 km/h.",
        exercise: "A 150 m train crosses a pole in 15 seconds. Find its speed in m/s and in km/h.",
        quiz: [
          {
            question: "A person covers equal distances at 60 km/h and 40 km/h. What is the average speed?",
            options: ["48 km/h", "50 km/h", "52 km/h", "45 km/h"],
            correctOption: 0,
            explanation: "For equal distances, average speed is the harmonic mean: 2 x 60 x 40 / 100 = 48 km/h."
          },
          {
            question: "A 150 m long train crosses a pole in 15 seconds. What is its speed?",
            options: ["10 m/s", "15 m/s", "36 m/s", "25 m/s"],
            correctOption: 0,
            explanation: "Speed = 150 / 15 = 10 m/s, which equals 36 km/h."
          }
        ]
      },
      {
        title: "Ratio, Proportion and Averages",
        content: "A ratio a:b divides a quantity into a + b equal parts. To split 50 in the ratio 2:3, the parts are 2/5 x 50 = 20 and 3/5 x 50 = 30. Average = Sum of values / Number of values. If the average of 5 numbers is 20, their sum is 100. When a new value is added, the new average can be found by combining the old sum with the new value and dividing by the new count.",
        example: "Average of 10, 20 and 30 = 60 / 3 = 20. Adding 40 gives sum 100 over 4 values, so the new average is 25.",
        exercise: "Three partners invest in the ratio 2:3:5 in a business that earns a profit of 1,000. Find each partner's share.",
        quiz: [
          {
            question: "Divide 50 in the ratio 2:3. What is the larger part?",
            options: ["20", "30", "25", "35"],
            correctOption: 1,
            explanation: "The parts are 20 and 30, so the larger part is 30."
          },
          {
            question: "What is the average of 10, 20 and 30?",
            options: ["15", "20", "25", "30"],
            correctOption: 1,
            explanation: "The sum is 60 and there are 3 values, so the average is 20."
          }
        ]
      }
    ]
  },
  {
    title: "Logical Reasoning for Competitive Exams",
    description: "Advanced reasoning for SSC, banking and state recruitment exams: blood relations, syllogisms and seating arrangements, with step-by-step methods and practice questions.",
    priceMinor: 29900,
    lessons: [
      {
        title: "Blood Relations",
        content: "Blood relation questions give a chain of relationships and ask how two people are related. Draw the family tree as you read. Keep gender in mind: a father's brother is an uncle, a mother's brother is a maternal uncle, and a sibling of one's mother is an aunt. When a person is described as the child of a sibling of your parent, they are your cousin.",
        example: "A is B's mother. C is A's brother. Draw A above B, C beside A. C is therefore B's maternal uncle.",
        exercise: "P is the only son of Q. R is Q's sister. Find R's relation to P.",
        quiz: [
          {
            question: "What is a father's brother called?",
            options: ["Uncle", "Nephew", "Cousin", "Father-in-law"],
            correctOption: 0,
            explanation: "A father's brother is the paternal uncle."
          },
          {
            question: "A is B's mother. C is A's brother. What is C to B?",
            options: ["Maternal uncle", "Father", "Grandfather", "Brother"],
            correctOption: 0,
            explanation: "C is the brother of B's mother, which makes C the maternal uncle of B."
          }
        ]
      },
      {
        title: "Syllogisms",
        content: "A syllogism gives two statements and asks whether a conclusion must follow. Treat the statements as Venn diagrams. 'All A are B' means the A circle sits entirely inside B. 'Some B are C' means the B and C circles overlap, but the overlap may not include any A. A conclusion is valid only if it is true in every possible diagram that matches the statements. If even one arrangement makes it false, it cannot be concluded.",
        example: "All cats are animals. Some animals are pets. Conclusion: Some cats are pets. This does not follow, because the pet animals may not include any cat.",
        exercise: "Statements: All A are B. Some B are C. Conclusion I: Some A are C. Conclusion II: Some C are A. Decide which, if either, follows.",
        quiz: [
          {
            question: "Statements: All cats are animals. Some animals are pets. Conclusion: Some cats are pets. Is it valid?",
            options: ["Definitely true", "Definitely false", "Cannot be definitely concluded", "Partly true"],
            correctOption: 2,
            explanation: "The pet animals may be entirely outside the cat category, so the conclusion does not necessarily follow."
          },
          {
            question: "Statements: All A are B. Some B are C. Conclusion: Some A are C. Is it valid?",
            options: ["Definitely true", "Cannot be definitely concluded", "Definitely false", "Partly true"],
            correctOption: 1,
            explanation: "The C-B overlap may lie entirely outside the A circle, so the conclusion is not guaranteed."
          }
        ]
      },
      {
        title: "Seating Arrangements and Directions",
        content: "Seating arrangement questions place people in a row or circle and ask for positions. For a linear row of n seats, the middle seat is at position (n + 1) / 2 from either end when n is odd. Directions follow a clock: turning right from North gives East, then South, then West. When a person faces a direction and turns right, the new facing direction is the next one clockwise. Solve by filling in the fixed clues first, then placing the remaining people.",
        example: "Five people sit in a row. The middle seat is position (5 + 1) / 2 = 3, which is the 3rd seat from either end.",
        exercise: "Priya faces North, turns right twice, then turns left once. Which direction does she face now?",
        quiz: [
          {
            question: "In a row of 5 seats, which seat is the middle one counted from either end?",
            options: ["2nd", "3rd", "4th", "5th"],
            correctOption: 1,
            explanation: "The middle position of 5 seats is (5 + 1) / 2 = 3."
          },
          {
            question: "A person faces North and turns right. Which direction do they face now?",
            options: ["North", "East", "South", "West"],
            correctOption: 1,
            explanation: "Turning right from North gives East."
          }
        ]
      }
    ]
  }
];

module.exports = { courses };